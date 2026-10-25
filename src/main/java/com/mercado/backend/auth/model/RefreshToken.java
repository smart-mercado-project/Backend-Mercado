package com.mercado.backend.auth.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "auth_refresh_tokens")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RefreshToken {
  @Id private UUID id;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "session_id", nullable = false)
  private AuthSession session;

  @Column(name = "token_hash", nullable = false, unique = true, length = 64)
  private String tokenHash;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @Column(name = "consumed_at")
  private Instant consumedAt;

  @Column(name = "replaced_by_id")
  private UUID replacedById;

  public RefreshToken(AuthSession session, String tokenHash, Instant createdAt) {
    this.id = UUID.randomUUID();
    this.session = session;
    this.tokenHash = tokenHash;
    this.createdAt = createdAt;
  }

  public void markConsumed(Instant now, UUID replacementId) {
    consumedAt = now;
    replacedById = replacementId;
  }
}
