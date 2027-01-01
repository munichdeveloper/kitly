package de.atstck.kitly.service;

import de.atstck.kitly.common.context.TenantContextHolder;
import de.atstck.kitly.dto.MembershipResponse;
import de.atstck.kitly.dto.UpdateMemberRequest;
import de.atstck.kitly.entity.Membership;
import de.atstck.kitly.entity.User;
import de.atstck.kitly.common.exception.BadRequestException;
import de.atstck.kitly.common.exception.ResourceNotFoundException;
import de.atstck.kitly.common.exception.UnauthorizedException;
import de.atstck.kitly.entitlement.listener.EntitlementVersionBumpEvent;
import de.atstck.kitly.repository.MembershipRepository;
import de.atstck.kitly.repository.UserRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class MembershipService {
    
    private final MembershipRepository membershipRepository;
    private final UserRepository userRepository;
    private final ApplicationEventPublisher eventPublisher;
    
    public MembershipService(MembershipRepository membershipRepository,
                            UserRepository userRepository,
                            ApplicationEventPublisher eventPublisher) {
        this.membershipRepository = membershipRepository;
        this.userRepository = userRepository;
        this.eventPublisher = eventPublisher;
    }
    
    public List<MembershipResponse> getTenantMembers(UUID tenantId, String currentUsername) {
        validateTenantAccess(tenantId);
        
        User currentUser = userRepository.findByUsername(currentUsername)
                .orElseThrow(() -> new ResourceNotFoundException("Current user not found"));
        
        List<Membership> memberships = membershipRepository.findByTenantId(tenantId);
        
        // The 2FA state is only visible to active OWNERs and ADMINs
        boolean includeTwoFactor = memberships.stream()
                .anyMatch(m -> m.getUser().getId().equals(currentUser.getId()) && canManageMembers(m));
        
        return memberships.stream()
                .map(m -> mapToMembershipResponse(m, includeTwoFactor))
                .collect(Collectors.toList());
    }
    
    @Transactional
    public MembershipResponse updateMember(UUID tenantId, UUID userId, 
                                          UpdateMemberRequest request, String currentUsername) {
        validateTenantAccess(tenantId);
        
        // Get current user's membership
        User currentUser = userRepository.findByUsername(currentUsername)
                .orElseThrow(() -> new ResourceNotFoundException("Current user not found"));
        
        // Lock first, so that all checks below see the state after concurrent changes
        List<Membership> memberships = membershipRepository.findByTenantIdForUpdate(tenantId);
        
        Membership currentUserMembership = findByUserId(memberships, currentUser.getId())
                .orElseThrow(() -> new UnauthorizedException("You are not a member of this tenant"));
        
        // Check if current user is an active OWNER or ADMIN
        if (!canManageMembers(currentUserMembership)) {
            throw new UnauthorizedException("Only an active OWNER or ADMIN can modify members");
        }
        
        // Get target membership
        Membership membership = findByUserId(memberships, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Member not found"));
        
        Membership.MembershipRole newRole = request.getRole() != null
                ? Membership.MembershipRole.valueOf(request.getRole())
                : membership.getRole();
        Membership.MembershipStatus newStatus = request.getStatus() != null
                ? Membership.MembershipStatus.valueOf(request.getStatus())
                : membership.getStatus();
        
        // Only an OWNER may grant OWNER or change an OWNER. This also keeps
        // everyone from raising their own role, as only OWNER and ADMIN get here.
        boolean involvesOwner = membership.getRole() == Membership.MembershipRole.OWNER
                || newRole == Membership.MembershipRole.OWNER;
        if (involvesOwner && currentUserMembership.getRole() != Membership.MembershipRole.OWNER) {
            throw new UnauthorizedException("Only an OWNER can grant the OWNER role or modify an OWNER");
        }
        
        // Prevent losing the last active OWNER
        if (isActiveOwner(membership.getRole(), membership.getStatus())
                && !isActiveOwner(newRole, newStatus)
                && memberships.stream().filter(m -> isActiveOwner(m.getRole(), m.getStatus())).count() <= 1) {
            throw new BadRequestException("Cannot demote, deactivate or suspend the last active OWNER");
        }
        
        // Update role if provided
        if (request.getRole() != null) {
            membership.setRole(Membership.MembershipRole.valueOf(request.getRole()));
        }
        
        // Update status if provided
        if (request.getStatus() != null) {
            membership.setStatus(Membership.MembershipStatus.valueOf(request.getStatus()));
        }
        
        membership = membershipRepository.save(membership);
        
        // Publish event to bump entitlement version
        eventPublisher.publishEvent(new EntitlementVersionBumpEvent(tenantId));
        
        return mapToMembershipResponse(membership, true);
    }
    
    private Optional<Membership> findByUserId(List<Membership> memberships, UUID userId) {
        return memberships.stream()
                .filter(m -> m.getUser().getId().equals(userId))
                .findFirst();
    }
    
    private boolean canManageMembers(Membership membership) {
        return membership.getStatus() == Membership.MembershipStatus.ACTIVE
                && (membership.getRole() == Membership.MembershipRole.OWNER
                    || membership.getRole() == Membership.MembershipRole.ADMIN);
    }
    
    private boolean isActiveOwner(Membership.MembershipRole role, Membership.MembershipStatus status) {
        return role == Membership.MembershipRole.OWNER && status == Membership.MembershipStatus.ACTIVE;
    }
    
    private void validateTenantAccess(UUID tenantId) {
        UUID contextTenantId = TenantContextHolder.getTenantId();
        if (contextTenantId != null && !contextTenantId.equals(tenantId)) {
            throw new UnauthorizedException("Access denied to this tenant");
        }
    }
    
    private MembershipResponse mapToMembershipResponse(Membership membership, boolean includeTwoFactor) {
        User user = membership.getUser();
        
        return MembershipResponse.builder()
                .id(membership.getId())
                .userId(user.getId())
                .username(user.getUsername())
                .email(user.getEmail())
                .firstName(user.getFirstName())
                .lastName(user.getLastName())
                .role(membership.getRole().name())
                .status(membership.getStatus().name())
                .joinedAt(membership.getJoinedAt())
                .twoFactorEnabled(includeTwoFactor ? Boolean.TRUE.equals(user.getTotpEnabled()) : null)
                .build();
    }
}
