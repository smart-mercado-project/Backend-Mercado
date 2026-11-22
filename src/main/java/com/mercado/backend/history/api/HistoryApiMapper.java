package com.mercado.backend.history.api;

import com.mercado.backend.common.api.Decimals;
import com.mercado.backend.history.application.ItemHistoryService;
import com.mercado.backend.history.application.PurchaseHistorySummaryView;
import com.mercado.backend.history.application.PurchaseSpendingSeriesView;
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
        toResponse(purchase.budgetResult()),
        purchase.lineCount(),
        purchase.categoryComposition() == null
            ? null
            : purchase.categoryComposition().stream().map(this::toResponse).toList(),
        purchase.lines() == null ? null : purchase.lines().stream().map(this::toResponse).toList(),
        purchase.shoppingListId(),
        purchase.shoppingListName(),
        purchase.checklist() == null
            ? null
            : purchase.checklist().stream().map(this::toResponse).toList());
  }

  public HistoryDtos.PurchaseHistorySummaryResponse toResponse(PurchaseHistorySummaryView summary) {
    return new HistoryDtos.PurchaseHistorySummaryResponse(
        new HistoryDtos.PeriodWindowResponse(
            summary.period().preset(),
            summary.period().from(),
            summary.period().to(),
            summary.period().previousFrom(),
            summary.period().previousTo()),
        summary.currency(),
        Decimals.money(summary.totalSpent()),
        Decimals.money(summary.averagePerPurchase()),
        summary.purchaseCount(),
        summary.totalItems(),
        toResponse(summary.changeFromPreviousPeriod()),
        summary.monthlySeries().stream().map(this::toResponse).toList(),
        new HistoryDtos.InsightsResponse(
            toResponse(summary.insights().spendingChange()),
            summary.insights().topCategories().stream().map(this::toResponse).toList(),
            toResponse(summary.insights().largestPriceIncrease())));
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

  public HistoryDtos.SpendingSeriesResponse toResponse(PurchaseSpendingSeriesView series) {
    return new HistoryDtos.SpendingSeriesResponse(
        series.from(),
        series.to(),
        series.timeZone(),
        series.granularity().name(),
        series.currency(),
        series.enoughData(),
        Decimals.money(series.totalSpent()),
        Decimals.money(series.averagePerBucket()),
        series.buckets().stream().map(this::toResponse).toList());
  }

  private HistoryDtos.SpendingBucketResponse toResponse(PurchaseSpendingSeriesView.Bucket bucket) {
    return new HistoryDtos.SpendingBucketResponse(
        bucket.start(),
        bucket.end(),
        bucket.partial(),
        Decimals.money(bucket.totalSpent()),
        bucket.purchaseCount());
  }

  private HistoryDtos.BudgetResultResponse toResponse(PurchaseView.BudgetResult result) {
    return result == null
        ? null
        : new HistoryDtos.BudgetResultResponse(
            result.status().name(), result.overBudget(), Decimals.money(result.amount()));
  }

  private HistoryDtos.CategoryShareResponse toResponse(PurchaseView.CategoryShare share) {
    return new HistoryDtos.CategoryShareResponse(
        share.categoryId(),
        share.categoryName(),
        share.categoryPath(),
        share.uncategorized(),
        share.itemCount(),
        Decimals.money(share.amount()),
        Decimals.money(share.sharePercent()));
  }

  private HistoryDtos.PeriodChangeResponse toResponse(PurchaseHistorySummaryView.PeriodChange c) {
    return new HistoryDtos.PeriodChangeResponse(
        Decimals.money(c.currentTotalSpent()),
        Decimals.money(c.previousTotalSpent()),
        Decimals.money(c.differenceAmount()),
        Decimals.money(c.changePercent()),
        c.direction().name());
  }

  private HistoryDtos.MonthlySpendResponse toResponse(PurchaseHistorySummaryView.MonthlySpend m) {
    return new HistoryDtos.MonthlySpendResponse(
        m.month(), Decimals.money(m.totalSpent()), m.purchaseCount(), m.totalItems());
  }

  private HistoryDtos.PriceIncreaseInsightResponse toResponse(
      PurchaseHistorySummaryView.PriceIncreaseInsight insight) {
    return insight == null
        ? null
        : new HistoryDtos.PriceIncreaseInsightResponse(
            insight.skuId(),
            insight.name(),
            insight.brand(),
            insight.variant(),
            quantity(insight.packageQuantity(), insight.packageUnitCode()),
            insight.priceUnitCode(),
            Decimals.money(insight.earlierPriceAmount()),
            insight.earlierObservedAt(),
            Decimals.money(insight.laterPriceAmount()),
            insight.laterObservedAt(),
            Decimals.money(insight.increaseAmount()),
            Decimals.money(insight.increasePercent()));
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
