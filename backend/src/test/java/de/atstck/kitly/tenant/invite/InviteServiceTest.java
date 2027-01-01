package de.atstck.kitly.tenant.invite;

import de.atstck.kitly.common.exception.UnauthorizedException;
import de.atstck.kitly.dto.InvitationRequest;
import de.atstck.kitly.entity.Invitation;
import de.atstck.kitly.entity.Membership;
import de.atstck.kitly.entity.Tenant;
import de.atstck.kitly.entity.User;
import de.atstck.kitly.repository.InvitationRepository;
import de.atstck.kitly.repository.MembershipRepository;
import de.atstck.kitly.repository.TenantRepository;
import de.atstck.kitly.repository.UserRepository;
import de.atstck.kitly.tenant.invite.mail.MailSender;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InviteServiceTest {

    @Mock
    private InvitationRepository invitationRepository;

    @Mock
    private TenantRepository tenantRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private MembershipRepository membershipRepository;

    @Mock
    private MailSender mailSender;

    @InjectMocks
    private InviteService inviteService;

    private final UUID tenantId = UUID.randomUUID();

    private void actor(Membership.MembershipRole role, Membership.MembershipStatus status) {
        User user = User.builder().id(UUID.randomUUID()).username("actor").build();
        Tenant tenant = Tenant.builder().id(tenantId).name("Test Tenant").build();
        when(userRepository.findByUsername("actor")).thenReturn(Optional.of(user));
        when(membershipRepository.findByTenantIdAndUserId(tenantId, user.getId()))
                .thenReturn(Optional.of(Membership.builder().user(user).role(role).status(status).build()));
        lenient().when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant));
    }

    private InvitationRequest ownerInvite() {
        return InvitationRequest.builder().email("new@example.com").role("OWNER").build();
    }

    @Test
    void adminCannotInviteOwner() {
        actor(Membership.MembershipRole.ADMIN, Membership.MembershipStatus.ACTIVE);

        assertThatThrownBy(() -> inviteService.createInvite(tenantId, ownerInvite(), "actor"))
                .isInstanceOf(UnauthorizedException.class);
        verify(invitationRepository, never()).save(any());
    }

    @Test
    void inactiveOwnerCannotInvite() {
        actor(Membership.MembershipRole.OWNER, Membership.MembershipStatus.INACTIVE);

        assertThatThrownBy(() -> inviteService.createInvite(tenantId, ownerInvite(), "actor"))
                .isInstanceOf(UnauthorizedException.class);
        verify(invitationRepository, never()).save(any());
    }

    @Test
    void ownerCanInviteOwner() {
        actor(Membership.MembershipRole.OWNER, Membership.MembershipStatus.ACTIVE);
        when(invitationRepository.save(any(Invitation.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        assertThat(inviteService.createInvite(tenantId, ownerInvite(), "actor").getRole()).isEqualTo("OWNER");
    }
}
