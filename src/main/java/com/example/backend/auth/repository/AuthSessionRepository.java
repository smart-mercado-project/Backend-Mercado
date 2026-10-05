package com.example.backend.auth.repository;

import com.example.backend.auth.model.AuthSession;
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
          + "where authSession.account.id = :accountId and authSession.revokedAt is null")
  int revokeActiveSessionsForAccount(
      @Param("accountId") UUID accountId, @Param("revokedAt") Instant revokedAt);

  @Modifying
  @Query("delete from AuthSession authSession where authSession.expiresAt < :cutoff")
  int deleteExpiredSessions(@Param("cutoff") Instant cutoff);
}
