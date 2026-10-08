package com.mercado.backend.history.model;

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
@Table(name = "purchases")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Purchase {
  @Id private UUID id;

  @Column(name = "user_id", nullable = false)
  private UUID userId;

  @Column(name = "source_session_id", nullable = false, unique = true)
  private UUID sourceSessionId;

  @Column(name = "store_id")
  private UUID storeId;

  @Column(name = "completed_at", nullable = false)
  private Instant completedAt;

  @Column(nullable = false, length = 3)
  private String currency;

  @Column(name = "budget_amount", precision = 14, scale = 2)
  private BigDecimal budgetAmount;

  @Column(name = "total_amount", nullable = false, precision = 14, scale = 2)
  private BigDecimal totalAmount;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;
}
