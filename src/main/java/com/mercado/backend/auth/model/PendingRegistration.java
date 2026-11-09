package com.mercado.backend.auth.model;

import com.mercado.backend.common.model.UserName;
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

@Entity
@Table(name = "pending_registrations")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PendingRegistration {
  @Id private UUID id;

  @Column(name = "first_name", nullable = false)
  private String firstName;

  @Column(name = "last_name", nullable = false)
  private String lastName;

  @Column(name = "email", nullable = false, unique = true, length = 254)
  private String email;

  @Column(name = "password_hash", nullable = false, length = 100)
  private String passwordHash;

  @Column(name = "code_hash", nullable = false, length = 100)
  private String codeHash;

  @Column(name = "validation_attempts", nullable = false)
  private int validationAttempts;

  @Column(name = "expires_at", nullable = false)
  private Instant expiresAt;

  @Column(name = "last_sent_at", nullable = false)
  private Instant lastSentAt;

  @Column(name = "accepted_terms_version", nullable = false, length = 32)
  private String acceptedTermsVersion;

  public PendingRegistration(
      UserName name,
      String email,
      String passwordHash,
      String acceptedTermsVersion,
      String codeHash,
      Instant expiresAt) {
    this.id = UUID.randomUUID();
    this.firstName = name.firstName();
    this.lastName = name.lastName();
    this.email = User.normalizeEmail(email);
    this.passwordHash = passwordHash;
    this.acceptedTermsVersion = acceptedTermsVersion;
    this.codeHash = codeHash;
    this.validationAttempts = 0;
    this.expiresAt = expiresAt;
    this.lastSentAt = Instant.now();
  }

  public void restart(
      UserName name,
      String passwordHash,
      String acceptedTermsVersion,
      String codeHash,
      Instant expiresAt) {
    this.firstName = name.firstName();
    this.lastName = name.lastName();
    this.passwordHash = passwordHash;
    this.acceptedTermsVersion = acceptedTermsVersion;
    renewCode(codeHash, expiresAt);
  }

  public void renewCode(String codeHash, Instant expiresAt) {
    this.codeHash = codeHash;
    this.expiresAt = expiresAt;
    this.validationAttempts = 0;
    this.lastSentAt = Instant.now();
  }

  public void registerFailedAttempt() {
    this.validationAttempts++;
  }

  public boolean isExpired(Instant now) {
    return !now.isBefore(expiresAt);
  }

  public boolean hasExceededAttempts(int maxAttempts) {
    return validationAttempts >= maxAttempts;
  }

  public boolean canResend(Instant now, Duration minInterval) {
    return !now.isBefore(lastSentAt.plus(minInterval));
  }
}
