package com.mercado.backend.shopping.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "shopping_sessions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ShoppingSession {
  @Id private UUID id;

  @Column(name = "user_id", nullable = false)
  private UUID userId;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  private ShoppingSessionStatus status;

  @Column(name = "budget_amount", precision = 14, scale = 2)
  private BigDecimal budgetAmount;

  @Column(nullable = false, length = 3)
  private String currency;

  @Column(name = "shopping_list_id")
  private UUID shoppingListId;

  @Column(name = "shopping_list_name_snapshot", length = 160)
  private String shoppingListNameSnapshot;

  @Column(name = "store_id")
  private UUID storeId;

  @Column(name = "started_at", nullable = false)
  private Instant startedAt;

  @Column(name = "completed_at")
  private Instant completedAt;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "last_activity_at", nullable = false)
  private Instant lastActivityAt;

  @Column(name = "idle_reminder_sent_at")
  private Instant idleReminderSentAt;

  @Version
  @Column(nullable = false)
  private long version;

  public static final String DEFAULT_CURRENCY = "BRL";

  /**
   * Starts a trip. The budget is an optional, informational ceiling. A null {@code id} gets a
   * generated one; a client-chosen ID must be checked as unused by the caller.
   */
  public static ShoppingSession start(
      UUID id,
      UUID userId,
      BigDecimal budgetAmount,
      UUID shoppingListId,
      String shoppingListName,
      Instant now) {
    requireValidBudget(budgetAmount);
    ShoppingSession session = new ShoppingSession();
    session.id = id == null ? UUID.randomUUID() : id;
    session.userId = Objects.requireNonNull(userId, "userId is required");
    session.status = ShoppingSessionStatus.ACTIVE;
    session.budgetAmount = budgetAmount;
    session.currency = DEFAULT_CURRENCY;
    session.shoppingListId = shoppingListId;
    session.shoppingListNameSnapshot = shoppingListName;
    session.startedAt = now;
    session.createdAt = now;
    session.lastActivityAt = now;
    return session;
  }

  public boolean isActive() {
    return status == ShoppingSessionStatus.ACTIVE;
  }

  public boolean isCompleted() {
    return status == ShoppingSessionStatus.COMPLETED;
  }

  public void changeBudget(BigDecimal amount) {
    requireActive();
    requireValidBudget(amount);
    this.budgetAmount = amount;
  }

  public void cancel() {
    requireActive();
    this.status = ShoppingSessionStatus.CANCELLED;
  }

  public void complete(Instant now) {
    requireActive();
    this.status = ShoppingSessionStatus.COMPLETED;
    this.completedAt = now;
  }

  private void requireActive() {
    if (!isActive()) {
      throw new IllegalStateException("Shopping session " + id + " is " + status);
    }
  }

  private static void requireValidBudget(BigDecimal amount) {
    if (amount != null && (amount.signum() < 0 || amount.scale() > 2)) {
      throw new IllegalArgumentException("budget must be a nonnegative amount with two decimals");
    }
  }

  /** Records that the user changed the trip; resets the idle-reminder clock. */
  public void touch(Instant now) {
    this.lastActivityAt = now;
  }
}
