package com.mercado.backend.history.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class HistoryDtos {
  private HistoryDtos() {}

  @Schema(
      name = "Purchase",
      description =
          "Immutable record of a completed shopping session acting as a digital receipt. "
              + "`totalAmount` is derived from recorded purchase lines; `remainingAmount` is "
              + "budget minus total at completion (not savings).")
  public record PurchaseResponse(
      UUID id,
      UUID sessionId,
      Instant completedAt,
      @Schema(example = "BRL") String currency,
      @Schema(example = "200.50") String budgetAmount,
      @Schema(example = "111.20") String totalAmount,
      @Schema(example = "89.30") String remainingAmount,
      @Schema(
              description =
                  "Present when the purchase had a budget. Indicates whether the purchase finished "
                      + "within or over the budget and by what non-negative amount.")
          BudgetResultResponse budgetResult,
      @Schema(example = "2") int lineCount,
      @Schema(
              description =
                  "Cart composition grouped by category snapshot; lines without a category are "
                      + "grouped explicitly under `Uncategorized`.")
          List<CategoryShareResponse> categoryComposition,
      @Schema(description = "Present when a single purchase is requested.")
          List<LineResponse> lines,
      UUID shoppingListId,
      String shoppingListName,
      @Schema(description = "Final manual checklist snapshot, present in purchase detail.")
          List<ChecklistItemResponse> checklist) {}

  @Schema(name = "PurchaseBudgetResult")
  public record BudgetResultResponse(
      @Schema(
              allowableValues = {"WITHIN_BUDGET", "OVER_BUDGET"},
              example = "WITHIN_BUDGET")
          String status,
      @Schema(example = "false") boolean overBudget,
      @Schema(
              example = "89.30",
              description = "Non-negative difference between the budget and the purchase total.")
          String amount) {}

  @Schema(name = "PurchaseCategoryShare")
  public record CategoryShareResponse(
      @Schema(description = "Category snapshot ID; omitted for uncategorized lines.")
          UUID categoryId,
      @Schema(example = "Coffee & Tea") String categoryName,
      @Schema(example = "Pantry > Coffee & Tea") String categoryPath,
      @Schema(example = "false") boolean uncategorized,
      @Schema(example = "1") int itemCount,
      @Schema(example = "55.60") String amount,
      @Schema(example = "50.00") String sharePercent) {}

  @Schema(name = "PurchaseLine")
  public record LineResponse(
      UUID id,
      UUID sessionListItemId,
      UUID skuId,
      String name,
      String brand,
      String variant,
      QuantityResponse packageContent,
      @Schema(example = "4") String quantity,
      @Schema(example = "PACKAGE") String unit,
      @Schema(example = "13.90") String priceAmount,
      @Schema(example = "PACKAGE") String priceUnit,
      @Schema(example = "55.60") String lineTotal,
      @Schema(example = "Coffee & Tea") String categoryName,
      @Schema(example = "Pantry > Coffee & Tea") String categoryPath) {}

  public record ChecklistItemResponse(
      UUID id,
      UUID sourceListItemId,
      UUID skuId,
      String name,
      String brand,
      String variant,
      QuantityResponse packageContent,
      String plannedQuantity,
      String plannedUnit,
      int position,
      String status,
      List<UUID> purchasedLineIds) {}

  @Schema(name = "PurchasePage")
  public record PurchasePageResponse(
      List<PurchaseResponse> items, int page, int size, long total) {}

  @Schema(name = "PurchaseQuantity")
  public record QuantityResponse(
      @Schema(example = "500") String quantity, @Schema(example = "G") String unit) {}

  @Schema(
      name = "PurchaseHistorySummary",
      description =
          "Smart History overview for a selected period: totals derived from purchase lines, "
              + "comparison against the preceding period of equal length, a 6-month UTC spending "
              + "series, and rule-based insights.")
  public record PurchaseHistorySummaryResponse(
      PeriodWindowResponse period,
      @Schema(example = "BRL") String currency,
      @Schema(example = "191.80") String totalSpent,
      @Schema(example = "95.90") String averagePerPurchase,
      @Schema(example = "2") long purchaseCount,
      @Schema(example = "4") long totalItems,
      PeriodChangeResponse changeFromPreviousPeriod,
      @Schema(
              description =
                  "Six chronological UTC calendar months ending at the period's anchor month.")
          List<MonthlySpendResponse> monthlySeries,
      InsightsResponse insights) {}

  @Schema(name = "HistoryPeriodWindow")
  public record PeriodWindowResponse(
      @Schema(
              allowableValues = {"7D", "30D", "3M", "6M", "1Y", "CUSTOM"},
              example = "30D")
          String preset,
      Instant from,
      Instant to,
      Instant previousFrom,
      Instant previousTo) {}

  @Schema(name = "HistoryPeriodChange")
  public record PeriodChangeResponse(
      @Schema(example = "191.80") String currentTotalSpent,
      @Schema(example = "100.00") String previousTotalSpent,
      @Schema(
              example = "91.80",
              description = "Signed difference: current period total minus previous period total.")
          String differenceAmount,
      @Schema(
              example = "91.80",
              nullable = true,
              description =
                  "Signed percentage change against the previous period; omitted when the previous "
                      + "period total is 0.00.")
          String changePercent,
      @Schema(
              allowableValues = {"INCREASED", "DECREASED", "UNCHANGED"},
              example = "INCREASED")
          String direction) {}

  @Schema(name = "MonthlySpend")
  public record MonthlySpendResponse(
      @Schema(example = "2026-10", description = "UTC calendar month in YYYY-MM format.")
          String month,
      @Schema(example = "191.80") String totalSpent,
      @Schema(example = "2") long purchaseCount,
      @Schema(example = "4") long totalItems) {}

  @Schema(
      name = "PurchaseHistoryInsights",
      description = "Rule-based insights derived from stored purchases in the period (no ML).")
  public record InsightsResponse(
      PeriodChangeResponse spendingChange,
      @Schema(description = "Up to 3 categories with the largest share of spending in the period.")
          List<CategoryShareResponse> topCategories,
      @Schema(
              nullable = true,
              description =
                  "Item bought in at least two purchases during the period with the largest "
                      + "observed unit-price increase; omitted when no item increased in price.")
          PriceIncreaseInsightResponse largestPriceIncrease) {}

  @Schema(name = "PriceIncreaseInsight")
  public record PriceIncreaseInsightResponse(
      UUID skuId,
      String name,
      String brand,
      String variant,
      QuantityResponse packageContent,
      @Schema(example = "PACKAGE") String priceUnit,
      @Schema(example = "13.90") String earlierPriceAmount,
      Instant earlierObservedAt,
      @Schema(example = "16.90") String laterPriceAmount,
      Instant laterObservedAt,
      @Schema(example = "3.00") String increaseAmount,
      @Schema(example = "21.58", nullable = true) String increasePercent) {}

  @Schema(
      name = "HistoryItem",
      description =
          "An item bought before with the last price paid. Show the price as a dated reference "
              + "and ask the shopper to confirm the shelf price.")
  public record HistoryItemResponse(
      UUID skuId,
      String name,
      String brand,
      String variant,
      QuantityResponse packageContent,
      LastPriceResponse lastPrice,
      @Schema(example = "3") long timesPurchased,
      Instant lastPurchasedAt) {}

  @Schema(name = "LastPrice")
  public record LastPriceResponse(
      @Schema(example = "13.90") String amount,
      @Schema(example = "PACKAGE") String unit,
      Instant observedAt) {}

  @Schema(name = "ItemHistory")
  public record ItemHistoryResponse(List<HistoryItemResponse> items) {}

  @Schema(
      name = "PurchaseSpendingSeries",
      description =
          "Adaptive spending-over-time series for the Smart History bar chart. Granularity is "
              + "selected automatically by range length (`DAY` up to 14 days, `WEEK` Monday–Sunday "
              + "for 15–120 days, `MONTH` over 120 days) in the configured application time zone.")
  public record SpendingSeriesResponse(
      @Schema(example = "2026-08-11") LocalDate from,
      @Schema(example = "2026-11-10") LocalDate to,
      @Schema(example = "America/Recife") String timeZone,
      @Schema(
              allowableValues = {"DAY", "WEEK", "MONTH"},
              example = "WEEK")
          String granularity,
      @Schema(example = "BRL") String currency,
      @Schema(
              example = "true",
              description =
                  "`false` when the selected range contains fewer than 2 purchases; the zero-filled "
                      + "buckets are still returned.")
          boolean enoughData,
      @Schema(example = "1832.40") String totalSpent,
      @Schema(
              example = "140.95",
              description =
                  "`totalSpent` divided by the total number of buckets (counting empty buckets), "
                      + "rounded to two decimal places.")
          String averagePerBucket,
      List<SpendingBucketResponse> buckets) {}

  @Schema(name = "SpendingBucket")
  public record SpendingBucketResponse(
      @Schema(example = "2026-08-11") LocalDate start,
      @Schema(example = "2026-08-16") LocalDate end,
      @Schema(
              example = "true",
              description =
                  "`true` when the first or last bucket covers only part of a week or calendar "
                      + "month.")
          boolean partial,
      @Schema(example = "210.30") String totalSpent,
      @Schema(example = "2") long purchaseCount) {}
}
