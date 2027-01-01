package de.atstck.kitly.repository;

import de.atstck.kitly.entity.Membership;
import de.atstck.kitly.entity.Membership.MembershipRole;
import de.atstck.kitly.entity.Membership.MembershipStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface MembershipRepository extends JpaRepository<Membership, UUID> {
    
    List<Membership> findByTenantId(UUID tenantId);
    
    List<Membership> findByUserId(UUID userId);
    
    Optional<Membership> findByTenantIdAndUserId(UUID tenantId, UUID userId);
    
    List<Membership> findByTenantIdAndStatus(UUID tenantId, MembershipStatus status);
    
    List<Membership> findByTenantIdAndRole(UUID tenantId, MembershipRole role);
    
    long countByTenantIdAndRole(UUID tenantId, MembershipRole role);
    
    long countByTenantIdAndStatus(UUID tenantId, MembershipStatus status);
    
    /** Sperrt alle Mitgliedschaften des Mandanten bis zum Ende der Transaktion. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Membership m where m.tenant.id = :tenantId order by m.id")
    List<Membership> findByTenantIdForUpdate(@Param("tenantId") UUID tenantId);
    
    boolean existsByTenantIdAndUserId(UUID tenantId, UUID userId);
}
