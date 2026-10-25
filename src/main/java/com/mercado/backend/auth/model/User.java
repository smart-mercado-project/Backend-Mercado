package com.mercado.backend.auth.model;

import com.mercado.backend.common.model.UserName;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "users")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class User {
  @Id private UUID id;

  @Column(name = "first_name", nullable = false)
  private String firstName;

  @Column(name = "last_name", nullable = false)
  private String lastName;

  @Column(name = "email", nullable = false, unique = true, length = 254)
  private String email;

  @Column(name = "password_hash", nullable = false, length = 100)
  private String passwordHash;

  @Column(name = "default_budget_amount", precision = 14, scale = 2)
  private BigDecimal defaultBudgetAmount;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @Column(name = "updated_at")
  private Instant updatedAt;

  public User(UserName name, String email, String passwordHash, BigDecimal defaultBudgetAmount) {
    this.id = UUID.randomUUID();
    this.firstName = name.firstName();
    this.lastName = name.lastName();
    this.email = normalizeEmail(email);
    this.passwordHash = passwordHash;
    this.defaultBudgetAmount = normalizeMoney(defaultBudgetAmount);
    this.createdAt = Instant.now();
  }

  public String getFullName() {
    return (firstName + " " + lastName).strip();
  }

  public String getDisplayName() {
    String last = lastName.isBlank() ? "" : lastName.substring(lastName.lastIndexOf(' ') + 1);
    return (firstName + " " + last).strip();
  }

  public void changePassword(String newPasswordHash) {
    this.passwordHash = newPasswordHash;
    this.updatedAt = Instant.now();
  }

  public static String normalizeEmail(String email) {
    return email.trim().toLowerCase(Locale.ROOT);
  }

  private static BigDecimal normalizeMoney(BigDecimal amount) {
    return amount == null ? null : amount.setScale(2, RoundingMode.HALF_UP);
  }

  public void updateProfile(UserName name, BigDecimal defaultBudgetAmount, Instant now) {
    this.firstName = name.firstName();
    this.lastName = name.lastName();
    this.defaultBudgetAmount = normalizeMoney(defaultBudgetAmount);
    this.updatedAt = now;
  }
}
