package de.atstck.kitly.repository;

import de.atstck.kitly.entity.Invitation;
import de.atstck.kitly.entity.Invitation.InvitationStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface InvitationRepository extends JpaRepository<Invitation, UUID> {
    
    /** Sperrt die Zeile, damit sich Annehmen und Zurückziehen nicht überholen. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Invitation> findByTokenHash(String tokenHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Invitation> findByIdAndTenantId(UUID id, UUID tenantId);
    
    List<Invitation> findByTenantId(UUID tenantId);
    
    List<Invitation> findByTenantIdAndStatus(UUID tenantId, InvitationStatus status);
    
    List<Invitation> findByEmailAndStatus(String email, InvitationStatus status);
}
