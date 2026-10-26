package com.mercado.backend.auth.repository;

import com.mercado.backend.auth.model.PasswordResetCode;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PasswordResetCodeRepository extends JpaRepository<PasswordResetCode, UUID> {
  /** Removes rows whose code expired and whose hourly send window is over. */
  @Modifying
  @Query(
      "delete from PasswordResetCode c where c.expiresAt < :now"
          + " and c.sendWindowStartedAt < :windowStartedBefore")
  int deleteExpired(
      @Param("now") Instant now, @Param("windowStartedBefore") Instant windowStartedBefore);
}
