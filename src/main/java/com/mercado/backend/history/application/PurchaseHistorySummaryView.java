package com.mercado.backend.history.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Purchase history overview for a selected period, including comparison with the immediately
 * preceding period of equal length, a 6-month UTC spending series, and rule-based insights.
 */
public record PurchaseHistorySummaryView(
    PeriodWindow period,
    String currency,
    BigDecimal totalSpent,
    BigDecimal averagePerPurchase,
    long purchaseCount,
    long totalItems,
    PeriodChange changeFromPreviousPeriod,
    List<MonthlySpend> monthlySeries,
    Insights insights) {

  public enum ChangeDirection {
    INCREASED,
    DECREASED,
    UNCHANGED
  }

  public record PeriodWindow(
      String preset, Instant from, Instant to, Instant previousFrom, Instant previousTo) {}

  public record PeriodChange(
      BigDecimal currentTotalSpent,
      BigDecimal previousTotalSpent,
      BigDecimal differenceAmount,
      BigDecimal changePercent,
      ChangeDirection direction) {}

  public record MonthlySpend(
      String month, BigDecimal totalSpent, long purchaseCount, long totalItems) {}

  public record Insights(
      PeriodChange spendingChange,
      List<PurchaseView.CategoryShare> topCategories,
      PriceIncreaseInsight largestPriceIncrease) {}

  public record PriceIncreaseInsight(
      UUID skuId,
      String name,
      String brand,
      String variant,
      BigDecimal packageQuantity,
      String packageUnitCode,
      String priceUnitCode,
      BigDecimal earlierPriceAmount,
      Instant earlierObservedAt,
      BigDecimal laterPriceAmount,
      Instant laterObservedAt,
      BigDecimal increaseAmount,
      BigDecimal increasePercent) {}
}
