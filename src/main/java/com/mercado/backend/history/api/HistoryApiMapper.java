package com.mercado.backend.history.api;

import com.mercado.backend.common.api.Decimals;
import com.mercado.backend.history.application.ItemHistoryService;
import com.mercado.backend.history.application.PurchaseView;
import java.math.BigDecimal;
import org.springframework.stereotype.Component;

@Component
public class HistoryApiMapper {
  public HistoryDtos.PurchaseResponse toResponse(PurchaseView purchase) {
    return new HistoryDtos.PurchaseResponse(
        purchase.id(),
        purchase.sessionId(),
        purchase.completedAt(),
        purchase.currency(),
        Decimals.money(purchase.budgetAmount()),
        Decimals.money(purchase.totalAmount()),
        Decimals.money(purchase.remainingAmount()),
        purchase.lineCount(),
        purchase.lines() == null ? null : purchase.lines().stream().map(this::toResponse).toList(),
        purchase.shoppingListId(),
        purchase.shoppingListName(),
        purchase.checklist() == null
            ? null
            : purchase.checklist().stream().map(this::toResponse).toList());
  }

  public HistoryDtos.HistoryItemResponse toResponse(ItemHistoryService.HistoryItem item) {
    return new HistoryDtos.HistoryItemResponse(
        item.skuId(),
        item.name(),
        item.brand(),
        item.variant(),
        quantity(item.packageQuantity(), item.packageUnitCode()),
        new HistoryDtos.LastPriceResponse(
            Decimals.money(item.lastPriceAmount()),
            item.lastPriceUnitCode(),
            item.lastPriceObservedAt()),
        item.timesPurchased(),
        item.lastPurchasedAt());
  }

  private HistoryDtos.LineResponse toResponse(PurchaseView.Line line) {
    return new HistoryDtos.LineResponse(
        line.id(),
        line.sessionListItemId(),
        line.skuId(),
        line.name(),
        line.brand(),
        line.variant(),
        quantity(line.packageQuantity(), line.packageUnitCode()),
        Decimals.quantity(line.quantity()),
        line.unitCode(),
        Decimals.money(line.priceAmount()),
        line.priceUnitCode(),
        Decimals.money(line.lineTotal()),
        line.categoryName(),
        line.categoryPath());
  }

  private HistoryDtos.ChecklistItemResponse toResponse(PurchaseView.ChecklistItem item) {
    return new HistoryDtos.ChecklistItemResponse(
        item.id(),
        item.sourceListItemId(),
        item.skuId(),
        item.name(),
        item.brand(),
        item.variant(),
        quantity(item.packageQuantity(), item.packageUnitCode()),
        Decimals.quantity(item.plannedQuantity()),
        item.plannedUnitCode(),
        item.position(),
        item.status(),
        item.purchasedLineIds());
  }

  private static HistoryDtos.QuantityResponse quantity(BigDecimal quantity, String unit) {
    return quantity == null
        ? null
        : new HistoryDtos.QuantityResponse(Decimals.quantity(quantity), unit);
  }
}
