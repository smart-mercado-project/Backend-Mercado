package com.mercado.backend.auth.repository;

import com.mercado.backend.auth.model.PasswordResetToken;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, UUID> {
  @Query(
      "SELECT prt FROM PasswordResetToken prt JOIN FETCH prt.user WHERE prt.tokenHash = :tokenHash")
  Optional<PasswordResetToken> findByTokenHashWithUser(@Param("tokenHash") String tokenHash);

  @org.springframework.data.jpa.repository.Modifying
  @Query("DELETE FROM PasswordResetToken prt WHERE prt.expiresAt < :cutoff")
  int deleteExpiredTokens(@Param("cutoff") java.time.Instant cutoff);
}
