package de.atstck.kitly.service;

import de.atstck.kitly.common.exception.BadRequestException;
import de.atstck.kitly.common.exception.UnauthorizedException;
import de.atstck.kitly.dto.MembershipResponse;
import de.atstck.kitly.dto.UpdateMemberRequest;
import de.atstck.kitly.entity.Membership;
import de.atstck.kitly.entity.Membership.MembershipRole;
import de.atstck.kitly.entity.Membership.MembershipStatus;
import de.atstck.kitly.entity.User;
import de.atstck.kitly.repository.MembershipRepository;
import de.atstck.kitly.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class MembershipServiceTest {

    @Mock
    private MembershipRepository membershipRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @InjectMocks
    private MembershipService membershipService;

    private final UUID tenantId = UUID.randomUUID();
    private final List<Membership> memberships = new ArrayList<>();

    @BeforeEach
    void setUp() {
        lenient().when(membershipRepository.findByTenantIdForUpdate(tenantId)).thenReturn(memberships);
        lenient().when(membershipRepository.findByTenantId(tenantId)).thenReturn(memberships);
        lenient().when(membershipRepository.save(any(Membership.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private Membership member(String username, MembershipRole role, MembershipStatus status) {
        User user = User.builder().id(UUID.randomUUID()).username(username).build();
        lenient().when(userRepository.findByUsername(username)).thenReturn(Optional.of(user));
        Membership membership = Membership.builder()
                .id(UUID.randomUUID()).user(user).role(role).status(status).build();
        memberships.add(membership);
        return membership;
    }

    private MembershipResponse update(Membership target, String role, String status, String actor) {
        return membershipService.updateMember(tenantId, target.getUser().getId(),
                new UpdateMemberRequest(role, status), actor);
    }

    @Test
    void adminCannotGrantOwnerNotEvenToThemselves() {
        Membership admin = member("admin", MembershipRole.ADMIN, MembershipStatus.ACTIVE);
        Membership other = member("other", MembershipRole.MEMBER, MembershipStatus.ACTIVE);

        assertThatThrownBy(() -> update(other, "OWNER", null, "admin"))
                .isInstanceOf(UnauthorizedException.class);
        assertThatThrownBy(() -> update(admin, "OWNER", null, "admin"))
                .isInstanceOf(UnauthorizedException.class);
        verify(membershipRepository, never()).save(any());
    }

    @ParameterizedTest
    @CsvSource(value = {"ADMIN,null", "null,INACTIVE", "null,SUSPENDED", "null,ACTIVE"}, nullValues = "null")
    void adminCannotModifyOwner(String role, String status) {
        member("admin", MembershipRole.ADMIN, MembershipStatus.ACTIVE);
        Membership owner = member("owner", MembershipRole.OWNER, MembershipStatus.ACTIVE);
        member("owner2", MembershipRole.OWNER, MembershipStatus.ACTIVE);

        assertThatThrownBy(() -> update(owner, role, status, "admin"))
                .isInstanceOf(UnauthorizedException.class);
        verify(membershipRepository, never()).save(any());
    }

    @ParameterizedTest
    @CsvSource(value = {"ADMIN,null", "MEMBER,null", "null,INACTIVE", "null,SUSPENDED"}, nullValues = "null")
    void lastActiveOwnerIsProtected(String role, String status) {
        Membership owner = member("owner", MembershipRole.OWNER, MembershipStatus.ACTIVE);
        member("inactive-owner", MembershipRole.OWNER, MembershipStatus.INACTIVE);

        assertThatThrownBy(() -> update(owner, role, status, "owner"))
                .isInstanceOf(BadRequestException.class);
        verify(membershipRepository, never()).save(any());
    }

    @Test
    void ownerCanBeDemotedWhileAnotherActiveOwnerExists() {
        Membership owner = member("owner", MembershipRole.OWNER, MembershipStatus.ACTIVE);
        member("owner2", MembershipRole.OWNER, MembershipStatus.ACTIVE);

        assertThat(update(owner, "ADMIN", null, "owner").getRole()).isEqualTo("ADMIN");
    }

    @ParameterizedTest
    @EnumSource(value = MembershipStatus.class, names = {"INACTIVE", "SUSPENDED"})
    void inactiveMembershipCannotModifyMembers(MembershipStatus status) {
        member("actor", MembershipRole.OWNER, status);
        Membership other = member("other", MembershipRole.MEMBER, MembershipStatus.ACTIVE);

        assertThatThrownBy(() -> update(other, "ADMIN", null, "actor"))
                .isInstanceOf(UnauthorizedException.class);
        verify(membershipRepository, never()).save(any());
    }

    @ParameterizedTest
    @EnumSource(value = MembershipRole.class, names = {"OWNER", "ADMIN"})
    void memberListShowsTwoFactorStateToOwnerAndAdmin(MembershipRole role) {
        member("viewer", role, MembershipStatus.ACTIVE);
        member("other", MembershipRole.MEMBER, MembershipStatus.ACTIVE).getUser().setTotpEnabled(true);

        assertThat(membershipService.getTenantMembers(tenantId, "viewer"))
                .extracting(MembershipResponse::getTwoFactorEnabled)
                .containsExactly(false, true);
    }

    @Test
    void memberListHidesTwoFactorStateFromMember() {
        member("viewer", MembershipRole.MEMBER, MembershipStatus.ACTIVE);
        member("other", MembershipRole.OWNER, MembershipStatus.ACTIVE).getUser().setTotpEnabled(true);

        assertThat(membershipService.getTenantMembers(tenantId, "viewer"))
                .extracting(MembershipResponse::getTwoFactorEnabled)
                .containsOnlyNulls();
    }
}
