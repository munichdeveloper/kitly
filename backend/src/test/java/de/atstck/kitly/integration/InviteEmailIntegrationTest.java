package de.atstck.kitly.integration;

import de.atstck.kitly.common.context.TenantContext;
import de.atstck.kitly.common.context.TenantContextHolder;
import de.atstck.kitly.common.exception.BadRequestException;
import de.atstck.kitly.common.exception.UnauthorizedException;
import de.atstck.kitly.dto.AcceptInviteRequest;
import de.atstck.kitly.dto.CreateInviteResponse;
import de.atstck.kitly.dto.InvitationRequest;
import de.atstck.kitly.entity.*;
import de.atstck.kitly.integration.builder.MembershipTestBuilder;
import de.atstck.kitly.integration.builder.PlanEntityTestBuilder;
import de.atstck.kitly.integration.builder.SubscriptionTestBuilder;
import de.atstck.kitly.integration.builder.TenantTestBuilder;
import de.atstck.kitly.integration.builder.UserTestBuilder;
import de.atstck.kitly.service.mail.MailSenderProvider;
import de.atstck.kitly.tenant.invite.InviteService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.sql.Connection;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(OutputCaptureExtension.class)
class InviteEmailIntegrationTest extends BaseIntegrationTest {

    private static final String PASSWORD = "not-a-real-password";

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private InviteService inviteService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Value("${app.frontend-app-url}")
    private String frontendAppUrl;

    @MockitoBean
    private MailSenderProvider mailSenderProvider;

    private final List<User> users = new ArrayList<>();
    private MockMvc mockMvc;
    private String suffix;
    private Role userRole;
    private User owner;
    private Tenant tenant;
    private PlanEntity plan;
    private Subscription subscription;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        suffix = UUID.randomUUID().toString().substring(0, 8);
        userRole = roleRepository.findByName(Role.RoleName.ROLE_USER)
                .orElseGet(() -> {
                    Role role = new Role();
                    role.setName(Role.RoleName.ROLE_USER);
                    return roleRepository.save(role);
                });
        plan = planRepository.save(PlanEntityTestBuilder.aPlanEntity().withCode("invite-" + suffix).build());
        owner = saveUser("owner-" + suffix);
        tenant = tenantRepository.save(TenantTestBuilder.aTenant()
                .withName("Invite Company")
                .withSlug("invite-" + suffix)
                .withDomain(suffix + ".example.com")
                .withOwner(owner)
                .build());
        addMember(owner, Membership.MembershipRole.OWNER);
        subscription = subscriptionRepository.save(SubscriptionTestBuilder.aSubscription()
                .withTenant(tenant)
                .withPlan(plan)
                .withStatus(Subscription.SubscriptionStatus.TRIALING)
                .withMaxSeats(10)
                .build());
    }

    @AfterEach
    void cleanUp() {
        TenantContextHolder.clear();
        invitationRepository.deleteAll(invitationRepository.findByTenantId(tenant.getId()));
        List<User> created = new ArrayList<>(users);
        userRepository.findByEmail(invitee()).ifPresent(created::add);
        for (User u : created) {
            membershipRepository.findByTenantIdAndUserId(tenant.getId(), u.getId())
                    .ifPresent(membershipRepository::delete);
        }
        subscriptionRepository.delete(subscriptionRepository.findById(subscription.getId()).orElseThrow());
        entitlementVersionRepository.findByTenant(tenant).ifPresent(entitlementVersionRepository::delete);
        tenantRepository.deleteById(tenant.getId());
        created.stream().map(User::getId).distinct().forEach(userRepository::deleteById);
        planRepository.deleteById(plan.getId());
    }

    @Test
    void invitationSendsOneMailAndLeaksNeitherTokenNorLink(CapturedOutput output) throws Exception {
        TenantContextHolder.setContext(TenantContext.of(tenant.getId()));

        String response = mockMvc.perform(post("/api/tenants/{tenantId}/invites", tenant.getId())
                        .with(user(owner.getUsername()).roles("OWNER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + invitee() + "\",\"role\":\"MEMBER\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.token").isEmpty())
                .andReturn().getResponse().getContentAsString();

        String token = sentToken();
        assertThat(response).doesNotContain(token).doesNotContain("accept-invite");
        assertThat(output.getAll()).doesNotContain(token).doesNotContain("accept-invite?token=");
    }

    @Test
    void failedDeliveryLeavesNoPendingInvitation() {
        doThrow(new RuntimeException("delivery failed"))
                .when(mailSenderProvider).sendHtmlMail(anyString(), any(), anyString(), anyString());

        assertThatThrownBy(this::invite).isInstanceOf(RuntimeException.class);
        assertThat(invitationRepository.findByTenantId(tenant.getId())).isEmpty();
    }

    @Test
    void revokedInvitationCannotBeAcceptedAndAddressCanBeInvitedAgain() throws Exception {
        CreateInviteResponse invitation = invite();
        String token = sentToken();
        TenantContextHolder.setContext(TenantContext.of(tenant.getId()));

        mockMvc.perform(delete("/api/tenants/{tenantId}/invites/{inviteId}", tenant.getId(), invitation.getId())
                        .with(user(owner.getUsername()).roles("OWNER")))
                .andExpect(status().isNoContent());

        assertThatThrownBy(() -> inviteService.acceptInvite(
                AcceptInviteRequest.builder().token(token).password(PASSWORD).build()))
                .isInstanceOf(BadRequestException.class);
        assertThat(userRepository.findByEmail(invitee())).isEmpty();
        assertThat(invite().getId()).isNotEqualTo(invitation.getId());
    }

    @Test
    void expiredInvitationDoesNotBlockANewOne() {
        CreateInviteResponse first = invite();
        Invitation stored = invitationRepository.findById(first.getId()).orElseThrow();
        stored.setExpiresAt(LocalDateTime.now().minusMinutes(1));
        invitationRepository.save(stored);

        CreateInviteResponse second = invite();

        assertThat(second.getId()).isNotEqualTo(first.getId());
        assertThat(invitationRepository.findById(first.getId()).orElseThrow().getStatus())
                .isEqualTo(Invitation.InvitationStatus.EXPIRED);
    }

    @Test
    void adminCannotRevokeOwnerInvitation() {
        User admin = saveUser("admin-" + suffix);
        addMember(admin, Membership.MembershipRole.ADMIN);
        CreateInviteResponse invitation = inviteService.createInvite(tenant.getId(),
                InvitationRequest.builder().email(invitee()).role("OWNER").build(), owner.getUsername());

        assertThatThrownBy(() -> inviteService.revokeInvite(tenant.getId(), invitation.getId(), admin.getUsername()))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void newUserNeedsPasswordAndCanLogInAfterwards() throws Exception {
        invite();
        String token = sentToken();

        mockMvc.perform(post("/api/invites/accept")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + token + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PASSWORD_REQUIRED"));
        assertThat(invitationRepository.findByTenantId(tenant.getId()))
                .allMatch(i -> i.getStatus() == Invitation.InvitationStatus.PENDING);

        mockMvc.perform(post("/api/invites/accept")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + token + "\",\"password\":\"" + PASSWORD
                                + "\",\"firstName\":\"New\",\"lastName\":\"Member\"}"))
                .andExpect(status().isOk());

        assertThat(userRepository.findByEmail(invitee()).orElseThrow().getEmailVerified()).isTrue();
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + invitee() + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void existingUserKeepsPassword() {
        User existing = userRepository.save(UserTestBuilder.aUser()
                .withUsername("invitee-" + suffix)
                .withEmail(invitee())
                .withRole(userRole)
                .build(passwordEncoder));
        invite();

        inviteService.acceptInvite(AcceptInviteRequest.builder()
                .token(sentToken())
                .password("another-placeholder-password")
                .build());

        assertThat(userRepository.findByEmail(invitee()).orElseThrow().getPassword())
                .isEqualTo(existing.getPassword());
        assertThat(membershipRepository.existsByTenantIdAndUserId(tenant.getId(), existing.getId())).isTrue();
    }

    @Test
    void migrationCancelsInvitationsThatWereNeverDelivered() throws Exception {
        CreateInviteResponse invitation = invite();
        String token = sentToken();

        // Flyway already applied V34 to the container, so run the script again on a known row
        try (Connection connection = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(connection, new EncodedResource(
                    new ClassPathResource("db/migration/V34__cancel_undelivered_invitations.sql")));
        }

        assertThat(invitationRepository.findById(invitation.getId()).orElseThrow().getStatus())
                .isEqualTo(Invitation.InvitationStatus.CANCELLED);
        assertThatThrownBy(() -> inviteService.acceptInvite(
                AcceptInviteRequest.builder().token(token).password(PASSWORD).build()))
                .isInstanceOf(BadRequestException.class);
        assertThat(userRepository.findByEmail(invitee())).isEmpty();
    }

    private String invitee() {
        return "invitee-" + suffix + "@example.com";
    }

    private CreateInviteResponse invite() {
        clearInvocations(mailSenderProvider);
        return inviteService.createInvite(tenant.getId(),
                InvitationRequest.builder().email(invitee()).role("MEMBER").build(), owner.getUsername());
    }

    /** Verifies that exactly one mail went to the invitee and returns the token from its link. */
    private String sentToken() {
        ArgumentCaptor<String> html = ArgumentCaptor.forClass(String.class);
        verify(mailSenderProvider).sendHtmlMail(eq(invitee()), any(), anyString(), html.capture());
        Matcher link = Pattern.compile("href=\"" + Pattern.quote(frontendAppUrl + "/accept-invite?token=")
                + "([A-Za-z0-9_-]+)\"").matcher(html.getValue());
        assertThat(link.find()).isTrue();
        return link.group(1);
    }

    private User saveUser(String username) {
        User saved = userRepository.save(UserTestBuilder.aUser()
                .withUsername(username)
                .withEmail(username + "@example.com")
                .withRole(userRole)
                .build(passwordEncoder));
        users.add(saved);
        return saved;
    }

    private void addMember(User member, Membership.MembershipRole role) {
        membershipRepository.save(MembershipTestBuilder.aMembership()
                .withTenant(tenant)
                .withUser(member)
                .withRole(role)
                .build());
    }
}
