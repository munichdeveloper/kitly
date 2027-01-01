package de.atstck.kitly.tenant.invite;

import de.atstck.kitly.common.exception.BadRequestException;
import de.atstck.kitly.common.exception.PasswordRequiredException;
import de.atstck.kitly.common.exception.ResourceNotFoundException;
import de.atstck.kitly.common.exception.UnauthorizedException;
import de.atstck.kitly.dto.AcceptInviteRequest;
import de.atstck.kitly.dto.CreateInviteResponse;
import de.atstck.kitly.dto.InvitationRequest;
import de.atstck.kitly.dto.InvitationResponse;
import de.atstck.kitly.dto.SignupRequest;
import de.atstck.kitly.entitlement.EntitlementService;
import de.atstck.kitly.entity.*;
import de.atstck.kitly.repository.*;
import de.atstck.kitly.tenant.invite.mail.MailSender;
import jakarta.validation.Validator;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class InviteService {
    
    private final InvitationRepository invitationRepository;
    private final TenantRepository tenantRepository;
    private final UserRepository userRepository;
    private final MembershipRepository membershipRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final RoleRepository roleRepository;
    private final MailSender mailSender;
    private final PasswordEncoder passwordEncoder;
    private final EntitlementService entitlementService;
    private final Validator validator;
    private final SecureRandom secureRandom = new SecureRandom();
    
    public InviteService(InvitationRepository invitationRepository,
                        TenantRepository tenantRepository,
                        UserRepository userRepository,
                        MembershipRepository membershipRepository,
                        SubscriptionRepository subscriptionRepository,
                        RoleRepository roleRepository,
                        MailSender mailSender,
                        PasswordEncoder passwordEncoder,
                        EntitlementService entitlementService,
                        Validator validator) {
        this.invitationRepository = invitationRepository;
        this.tenantRepository = tenantRepository;
        this.userRepository = userRepository;
        this.membershipRepository = membershipRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.roleRepository = roleRepository;
        this.mailSender = mailSender;
        this.passwordEncoder = passwordEncoder;
        this.entitlementService = entitlementService;
        this.validator = validator;
    }
    
    @Transactional
    public CreateInviteResponse createInvite(UUID tenantId, InvitationRequest request, String currentUsername) {
        // Get current user and validate permissions
        User currentUser = userRepository.findByUsername(currentUsername)
                .orElseThrow(() -> new ResourceNotFoundException("Current user not found"));
        
        Membership currentUserMembership = membershipRepository.findByTenantIdAndUserId(tenantId, currentUser.getId())
                .orElseThrow(() -> new UnauthorizedException("You are not a member of this tenant"));
        
        // Check if current user has OWNER or ADMIN role
        if (currentUserMembership.getRole() != Membership.MembershipRole.OWNER &&
            currentUserMembership.getRole() != Membership.MembershipRole.ADMIN) {
            throw new UnauthorizedException("Only OWNER or ADMIN can create invitations");
        }
        if (currentUserMembership.getStatus() != Membership.MembershipStatus.ACTIVE) {
            throw new UnauthorizedException("Membership is not active");
        }
        
        // Get tenant
        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found"));
        
        // Validate role
        Membership.MembershipRole membershipRole;
        try {
            membershipRole = Membership.MembershipRole.valueOf(request.getRole().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Invalid role: " + request.getRole());
        }
        
        if (membershipRole == Membership.MembershipRole.OWNER
                && currentUserMembership.getRole() != Membership.MembershipRole.OWNER) {
            throw new UnauthorizedException("Only an OWNER can invite a new OWNER");
        }
        
        // Check if user is already a member
        if (userRepository.findByEmail(request.getEmail()).isPresent()) {
            User existingUser = userRepository.findByEmail(request.getEmail()).get();
            if (membershipRepository.existsByTenantIdAndUserId(tenantId, existingUser.getId())) {
                throw new BadRequestException("User is already a member of this tenant");
            }
        }
        
        // Check if there's already a pending invitation for this email
        List<Invitation> pendingInvites = invitationRepository.findByEmailAndStatus(
                request.getEmail(), 
                Invitation.InvitationStatus.PENDING
        );
        for (Invitation pending : pendingInvites) {
            if (!pending.getTenant().getId().equals(tenantId)) {
                continue;
            }
            if (!pending.getExpiresAt().isBefore(LocalDateTime.now())) {
                throw new BadRequestException("There is already a pending invitation for this email");
            }
            pending.setStatus(Invitation.InvitationStatus.EXPIRED);
            invitationRepository.save(pending);
        }
        
        // Generate random 32-byte token
        byte[] tokenBytes = new byte[32];
        secureRandom.nextBytes(tokenBytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes);
        
        // Hash the token with SHA-256
        String tokenHash = hashToken(token);
        
        // Create invitation
        Invitation invitation = Invitation.builder()
                .tenant(tenant)
                .email(request.getEmail())
                .role(membershipRole.name())
                .tokenHash(tokenHash)
                .invitedBy(currentUser)
                .status(Invitation.InvitationStatus.PENDING)
                .build();
        
        invitation = invitationRepository.save(invitation);
        
        // Send email with plain token (never store, log or return this).
        // A failure propagates and rolls back the invitation.
        mailSender.sendInvite(request.getEmail(), token, tenant.getName());
        
        return CreateInviteResponse.builder()
                .id(invitation.getId())
                .tenantId(tenant.getId())
                .email(invitation.getEmail())
                .role(invitation.getRole())
                .expiresAt(invitation.getExpiresAt())
                .build();
    }
    
    @Transactional
    public void acceptInvite(AcceptInviteRequest request) {
        String token = request.getToken();
        String tokenHash = hashToken(token);
        
        // Find invitation by token hash
        Invitation invitation = invitationRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> new BadRequestException("Invalid invitation token"));
        
        // Check if invitation is already accepted
        if (invitation.getStatus() != Invitation.InvitationStatus.PENDING) {
            throw new BadRequestException("Invitation has already been " + invitation.getStatus().name().toLowerCase());
        }
        
        // Check if invitation is expired
        if (invitation.getExpiresAt().isBefore(LocalDateTime.now())) {
            invitation.setStatus(Invitation.InvitationStatus.EXPIRED);
            invitationRepository.save(invitation);
            throw new BadRequestException("Invitation has expired");
        }
        
        // Check seat limit
        checkSeatLimit(invitation.getTenant().getId());
        
        // Auto-provision user if not exists
        User user = userRepository.findByEmail(invitation.getEmail())
                .orElseGet(() -> createUser(invitation.getEmail(), request));
        
        // Check if user is already a member
        if (membershipRepository.existsByTenantIdAndUserId(invitation.getTenant().getId(), user.getId())) {
            throw new BadRequestException("User is already a member of this tenant");
        }
        
        // Create membership
        Membership.MembershipRole role = Membership.MembershipRole.valueOf(invitation.getRole());
        Membership membership = Membership.builder()
                .tenant(invitation.getTenant())
                .user(user)
                .role(role)
                .status(Membership.MembershipStatus.ACTIVE)
                .build();
        
        membershipRepository.save(membership);
        
        // Mark invitation as accepted
        invitation.setStatus(Invitation.InvitationStatus.ACCEPTED);
        invitation.setAcceptedAt(LocalDateTime.now());
        invitationRepository.save(invitation);
        
        // Bump entitlement version (seat count changed)
        bumpEntitlementVersion(invitation.getTenant().getId());
    }
    
    @Transactional
    public void revokeInvite(UUID tenantId, UUID inviteId, String currentUsername) {
        User currentUser = userRepository.findByUsername(currentUsername)
                .orElseThrow(() -> new ResourceNotFoundException("Current user not found"));

        Membership currentUserMembership = membershipRepository.findByTenantIdAndUserId(tenantId, currentUser.getId())
                .orElseThrow(() -> new UnauthorizedException("You are not a member of this tenant"));

        if (currentUserMembership.getRole() != Membership.MembershipRole.OWNER &&
            currentUserMembership.getRole() != Membership.MembershipRole.ADMIN) {
            throw new UnauthorizedException("Only OWNER or ADMIN can revoke invitations");
        }
        if (currentUserMembership.getStatus() != Membership.MembershipStatus.ACTIVE) {
            throw new UnauthorizedException("Membership is not active");
        }

        Invitation invitation = invitationRepository.findByIdAndTenantId(inviteId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Invitation not found"));

        if (Membership.MembershipRole.OWNER.name().equals(invitation.getRole())
                && currentUserMembership.getRole() != Membership.MembershipRole.OWNER) {
            throw new UnauthorizedException("Only an OWNER can revoke an OWNER invitation");
        }
        if (invitation.getStatus() != Invitation.InvitationStatus.PENDING) {
            throw new BadRequestException("Invitation has already been " + invitation.getStatus().name().toLowerCase());
        }

        invitation.setStatus(Invitation.InvitationStatus.CANCELLED);
        invitationRepository.save(invitation);
    }

    public List<InvitationResponse> listPendingInvites(UUID tenantId, String currentUsername) {
        // Get current user and validate permissions
        User currentUser = userRepository.findByUsername(currentUsername)
                .orElseThrow(() -> new ResourceNotFoundException("Current user not found"));
        
        Membership currentUserMembership = membershipRepository.findByTenantIdAndUserId(tenantId, currentUser.getId())
                .orElseThrow(() -> new UnauthorizedException("You are not a member of this tenant"));
        
        // Check if current user has OWNER or ADMIN role
        if (currentUserMembership.getRole() != Membership.MembershipRole.OWNER &&
            currentUserMembership.getRole() != Membership.MembershipRole.ADMIN) {
            throw new UnauthorizedException("Only OWNER or ADMIN can view invitations");
        }
        
        List<Invitation> invitations = invitationRepository.findByTenantIdAndStatus(
                tenantId, 
                Invitation.InvitationStatus.PENDING
        );
        
        return invitations.stream()
                .map(this::mapToInvitationResponse)
                .collect(Collectors.toList());
    }
    
    private void checkSeatLimit(UUID tenantId) {
        // ACTIVE and TRIALING both grant access; ACTIVE is ordered first
        Subscription subscription = subscriptionRepository.findAccessSubscriptions(tenantId).stream()
                .findFirst()
                .orElseThrow(() -> new BadRequestException("No active subscription found"));
        
        Integer maxSeats = subscription.getMaxSeats();
        
        // If maxSeats is null (unlimited), no check needed
        if (maxSeats == null) {
            return;
        }
        
        // Count all active memberships in a single query
        long currentMemberCount = membershipRepository.countByTenantIdAndStatus(
                tenantId, 
                Membership.MembershipStatus.ACTIVE
        );
        
        if (currentMemberCount >= maxSeats) {
            throw new BadRequestException("Seat limit reached. Cannot accept invitation.");
        }
    }
    
    private void bumpEntitlementVersion(UUID tenantId) {
        // Delegate to EntitlementService for version bumping
        entitlementService.bumpEntitlementVersion(tenantId);
    }
    
    private User createUser(String email, AcceptInviteRequest request) {
        String password = request.getPassword();
        if (password == null || password.isBlank()) {
            throw new PasswordRequiredException();
        }
        // Same password rules as registration
        validator.validateValue(SignupRequest.class, "password", password).stream()
                .findFirst()
                .ifPresent(violation -> {
                    throw new BadRequestException("Password " + violation.getMessage());
                });
        
        // Generate a random username from email
        String emailPrefix = email.contains("@") ? email.split("@")[0] : "user";
        String username = emailPrefix + "-" + UUID.randomUUID().toString().substring(0, 8);
        
        User user = User.builder()
                .username(username)
                .email(email)
                .password(passwordEncoder.encode(password))
                .firstName(request.getFirstName())
                .lastName(request.getLastName())
                .isActive(true)
                .emailVerified(true) // the invitation link proves access to the mailbox
                .build();
        
        // Assign default USER role
        Role userRole = roleRepository.findByName(Role.RoleName.ROLE_USER)
                .orElseThrow(() -> new RuntimeException("Default role not found"));
        user.getRoles().add(userRole);
        
        return userRepository.save(user);
    }
    
    private String hashToken(String token) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(token.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 algorithm not available", e);
        }
    }
    
    private InvitationResponse mapToInvitationResponse(Invitation invitation) {
        return InvitationResponse.builder()
                .id(invitation.getId())
                .tenantId(invitation.getTenant().getId())
                .teamId(invitation.getTeam() != null ? invitation.getTeam().getId() : null)
                .email(invitation.getEmail())
                .role(invitation.getRole())
                .status(invitation.getStatus().name())
                .invitedByUsername(invitation.getInvitedBy().getUsername())
                .invitedAt(invitation.getInvitedAt())
                .expiresAt(invitation.getExpiresAt())
                .acceptedAt(invitation.getAcceptedAt())
                .build();
    }
}
