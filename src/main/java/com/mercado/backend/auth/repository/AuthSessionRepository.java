package com.mercado.backend.auth.repository;

import com.mercado.backend.auth.model.AuthSession;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AuthSessionRepository extends JpaRepository<AuthSession, UUID> {
  @Modifying
  @Query(
      "update AuthSession authSession set authSession.revokedAt = :revokedAt "
          + "where authSession.user.id = :userId and authSession.revokedAt is null")
  int revokeActiveSessionsForUser(
      @Param("userId") UUID userId, @Param("revokedAt") Instant revokedAt);

  @Modifying
  @Query("delete from AuthSession authSession where authSession.expiresAt < :cutoff")
  int deleteExpiredSessions(@Param("cutoff") Instant cutoff);
}
