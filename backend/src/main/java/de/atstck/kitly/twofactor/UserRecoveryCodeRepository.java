package de.atstck.kitly.twofactor;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.UUID;

public interface UserRecoveryCodeRepository extends JpaRepository<UserRecoveryCode, UUID> {

    @Modifying
    @Query("delete from UserRecoveryCode c where c.userId = :userId")
    void deleteAllByUserId(@Param("userId") UUID userId);

    /** Verbraucht einen Code atomar; 0 = unbekannt oder schon benutzt. */
    @Modifying
    @Query("update UserRecoveryCode c set c.usedAt = :now "
            + "where c.userId = :userId and c.codeHash = :hash and c.usedAt is null")
    int markUsed(@Param("userId") UUID userId, @Param("hash") String hash, @Param("now") LocalDateTime now);
}
