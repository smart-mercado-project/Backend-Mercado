package com.mercado.backend.profile.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "user_profiles")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserProfile {
  @Id
  @Column(name = "user_id")
  private UUID userId;

  @Column(nullable = false, length = 160)
  private String name;

  @Column(name = "default_budget_amount", precision = 14, scale = 2)
  private BigDecimal defaultBudgetAmount;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;
}
