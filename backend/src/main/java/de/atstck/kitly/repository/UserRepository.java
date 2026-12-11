package de.atstck.kitly.repository;

import de.atstck.kitly.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface UserRepository extends JpaRepository<User, UUID> {
    
    Optional<User> findByUsername(String username);
    
    Optional<User> findByEmail(String email);
    
    Boolean existsByUsername(String username);
    
    Boolean existsByEmail(String email);
    
    List<User> findByTenantId(UUID tenantId);

    /** Verbraucht einen TOTP-Zeitschritt atomar; 0 = Schritt war schon verbraucht (Replay). */
    @Modifying
    @Query("update User u set u.totpLastUsedStep = :step where u.id = :id "
            + "and (u.totpLastUsedStep is null or u.totpLastUsedStep < :step)")
    int claimTotpStep(@Param("id") UUID id, @Param("step") long step);
}
