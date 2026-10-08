package com.mercado.backend.shopping.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "cart_item_substitutions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CartItemSubstitution {
  @Id private UUID id;

  @Column(name = "shopping_session_id", nullable = false)
  private UUID shoppingSessionId;

  @Column(name = "source_cart_item_id", nullable = false)
  private UUID sourceCartItemId;

  @Column(name = "replacement_cart_item_id", nullable = false)
  private UUID replacementCartItemId;

  @Column(name = "original_total_amount", nullable = false, precision = 14, scale = 2)
  private BigDecimal originalTotalAmount;

  @Column(name = "replacement_total_amount", nullable = false, precision = 14, scale = 2)
  private BigDecimal replacementTotalAmount;

  @Column(name = "estimated_savings_amount", nullable = false, precision = 14, scale = 2)
  private BigDecimal estimatedSavingsAmount;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  private SubstitutionStatus status;

  @Column(name = "applied_at", nullable = false)
  private Instant appliedAt;

  @Column(name = "reverted_at")
  private Instant revertedAt;
}
