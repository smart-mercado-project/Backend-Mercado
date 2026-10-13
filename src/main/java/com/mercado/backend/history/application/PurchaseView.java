package com.mercado.backend.history.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A completed purchase.
 *
 * @param remainingAmount budget minus total at completion; null without a budget. Not savings.
 * @param lines the recorded lines; null in list views
 */
public record PurchaseView(
    UUID id,
    UUID sessionId,
    Instant completedAt,
    String currency,
    BigDecimal budgetAmount,
    BigDecimal totalAmount,
    BigDecimal remainingAmount,
    int lineCount,
    List<Line> lines,
    UUID shoppingListId,
    String shoppingListName,
    List<ChecklistItem> checklist) {

  public record Line(
      UUID id,
      UUID sessionListItemId,
      UUID skuId,
      String name,
      String brand,
      String variant,
      BigDecimal packageQuantity,
      String packageUnitCode,
      BigDecimal quantity,
      String unitCode,
      BigDecimal priceAmount,
      String priceUnitCode,
      BigDecimal lineTotal,
      String categoryName,
      String categoryPath) {}

  public record ChecklistItem(
      UUID id,
      UUID sourceListItemId,
      UUID skuId,
      String name,
      String brand,
      String variant,
      BigDecimal packageQuantity,
      String packageUnitCode,
      BigDecimal plannedQuantity,
      String plannedUnitCode,
      int position,
      String status,
      List<UUID> purchasedLineIds) {}
}
