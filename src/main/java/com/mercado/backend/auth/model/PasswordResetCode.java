package com.mercado.backend.auth.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * The user's current password-reset code and how many codes were sent in the current hour. The row
 * survives an expired or exhausted code so the hourly limit cannot be reset by failing.
 */
@Entity
@Table(name = "password_reset_codes")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PasswordResetCode {
  public static final Duration SEND_WINDOW = Duration.ofHours(1);
  public static final int MAX_SENDS_PER_WINDOW = 5;

  @Id
  @Column(name = "user_id")
  private UUID userId;

  @Column(name = "code_hash", nullable = false, length = 100)
  private String codeHash;

  @Column(name = "failed_attempts", nullable = false)
  private int failedAttempts;

  @Column(name = "expires_at", nullable = false)
  private Instant expiresAt;

  @Column(name = "last_sent_at", nullable = false)
  private Instant lastSentAt;

  @Column(name = "send_window_started_at", nullable = false)
  private Instant sendWindowStartedAt;

  @Column(name = "send_count", nullable = false)
  private int sendCount;

  public PasswordResetCode(UUID userId, String codeHash, Instant now, Instant expiresAt) {
    this.userId = userId;
    this.codeHash = codeHash;
    this.failedAttempts = 0;
    this.expiresAt = expiresAt;
    this.lastSentAt = now;
    this.sendWindowStartedAt = now;
    this.sendCount = 1;
  }

  /** Whether a new code may be sent: not too soon after the last one and within the hourly cap. */
  public boolean canSend(Instant now, Duration minInterval) {
    if (now.isBefore(lastSentAt.plus(minInterval))) {
      return false;
    }
    return windowHasEnded(now) || sendCount < MAX_SENDS_PER_WINDOW;
  }

  public void renew(String codeHash, Instant now, Instant expiresAt) {
    if (windowHasEnded(now)) {
      this.sendWindowStartedAt = now;
      this.sendCount = 0;
    }
    this.sendCount++;
    this.codeHash = codeHash;
    this.failedAttempts = 0;
    this.expiresAt = expiresAt;
    this.lastSentAt = now;
  }

  public boolean isUsable(Instant now, int maxAttempts) {
    return now.isBefore(expiresAt) && failedAttempts < maxAttempts;
  }

  public void registerFailedAttempt() {
    this.failedAttempts++;
  }

  private boolean windowHasEnded(Instant now) {
    return !now.isBefore(sendWindowStartedAt.plus(SEND_WINDOW));
  }
}
