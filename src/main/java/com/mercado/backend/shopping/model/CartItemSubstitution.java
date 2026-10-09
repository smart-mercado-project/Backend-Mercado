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

  public static CartItemSubstitution apply(
      UUID shoppingSessionId,
      UUID sourceCartItemId,
      UUID replacementCartItemId,
      BigDecimal originalTotal,
      BigDecimal replacementTotal,
      Instant now) {
    CartItemSubstitution substitution = new CartItemSubstitution();
    substitution.id = UUID.randomUUID();
    substitution.shoppingSessionId = shoppingSessionId;
    substitution.sourceCartItemId = sourceCartItemId;
    substitution.replacementCartItemId = replacementCartItemId;
    substitution.originalTotalAmount = originalTotal;
    substitution.replacementTotalAmount = replacementTotal;
    substitution.estimatedSavingsAmount =
        originalTotal.subtract(replacementTotal).max(BigDecimal.ZERO);
    substitution.status = SubstitutionStatus.APPLIED;
    substitution.appliedAt = now;
    return substitution;
  }

  public boolean isApplied() {
    return status == SubstitutionStatus.APPLIED;
  }

  public void revert(Instant now) {
    if (!isApplied()) {
      throw new IllegalStateException("Substitution " + id + " is already reverted");
    }
    status = SubstitutionStatus.REVERTED;
    revertedAt = now;
  }
}
