package com.mercado.backend.flows;

import static org.assertj.core.api.Assertions.assertThat;

import com.mercado.backend.support.FakeCatalogTestSupport;
import com.mercado.backend.support.FakeProductCatalogProvider;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * End-to-end HTTP flow tests for US17 (UC021) and US22: Smart History overview summary, adaptive
 * spending-series chart, rule-based insights, period filtering, and digital receipts.
 */
class PurchaseHistorySummaryFlowTest extends FakeCatalogTestSupport {
  private static final ZoneId RECIFE = ZoneId.of("America/Recife");

  @Autowired JdbcClient jdbc;

  @Test
  void summarizesHistoryFiltersPeriodsComputesReceiptsAndIsolatesUsers() {
    TestUser shopper = registerUser();
    TestUser otherUser = registerUser();

    String coffeeBarcode =
        externalProduct(
            FakeProductCatalogProvider.FOOD,
            "Café Pilão",
            "Pilão",
            "500",
            "G",
            "pantry-coffee-and-tea");
    String milkBarcode =
        externalProduct(
            FakeProductCatalogProvider.FOOD,
            "Leite Integral",
            "Itambé",
            "1",
            "L",
            "dairy-and-deli-milk");

    String coffeeSku =
        get("/api/catalog/lookup?barcode=" + coffeeBarcode, shopper).string("sku.id");
    String milkSku = get("/api/catalog/lookup?barcode=" + milkBarcode, shopper).string("sku.id");

    // Anchor around 12:00 in America/Recife so relative windows are deterministic
    ZonedDateTime nowRecife =
        Instant.now().atZone(RECIFE).withHour(12).withMinute(0).withSecond(0).withNano(0);
    Instant fiveMonthsAgo = nowRecife.minusMonths(5).withDayOfMonth(10).toInstant();
    Instant fortyDaysAgo = nowRecife.minusDays(40).toInstant();
    Instant twelveDaysAgo = nowRecife.minusDays(12).toInstant();
    Instant twoDaysAgo = nowRecife.minusDays(2).toInstant();

    // Empty state for a user with no purchases returns zeros, not errors
    Json emptySummary = get("/api/purchases/summary", shopper);
    assertThat(emptySummary.status()).isEqualTo(HttpStatus.OK);
    assertThat(emptySummary.string("totalSpent")).isEqualTo("0.00");
    assertThat(emptySummary.string("averagePerPurchase")).isEqualTo("0.00");
    assertThat(emptySummary.at("purchaseCount")).isEqualTo(0);
    assertThat(emptySummary.at("totalItems")).isEqualTo(0);
    assertThat(emptySummary.string("changeFromPreviousPeriod.direction")).isEqualTo("UNCHANGED");
    assertThat(emptySummary.list("monthlySeries")).hasSize(6);
    assertThat(emptySummary.list("insights.topCategories")).isEmpty();
    assertThat(emptySummary.at("insights.largestPriceIncrease")).isNull();

    // 1) Purchase 5 months ago (within budget): Milk 2 * 4.50 = 9.00, budget 20.00
    String oldPurchaseId =
        completeAt(
            shopper,
            "20.00",
            fiveMonthsAgo,
            Map.of("skuId", milkSku, "quantity", "2", "unit", "PACKAGE", "priceAmount", "4.50"));

    // 2) Purchase 40 days ago (inside previous 30D window, WITHIN_BUDGET):
    // Budget 120.00; Coffee 2 * 13.90 = 27.80 + Milk 4 * 5.00 = 20.00 -> Total 47.80 (within by
    // 72.20)
    String withinBudgetPurchaseId =
        completeAt(
            shopper,
            "120.00",
            fortyDaysAgo,
            Map.of("skuId", coffeeSku, "quantity", "2", "unit", "PACKAGE", "priceAmount", "13.90"),
            Map.of("skuId", milkSku, "quantity", "4", "unit", "PACKAGE", "priceAmount", "5.00"));

    // 3) Purchase 12 days ago (inside current 30D window, outside 7D, OVER_BUDGET):
    // Budget 50.00; Coffee 2 * 15.00 = 30.00 + Manual Bread 1.5 KG * 16.00 = 24.00 -> Total 54.00
    // (over by 4.00)
    String overBudgetPurchaseId =
        completeAt(
            shopper,
            "50.00",
            twelveDaysAgo,
            Map.of("skuId", coffeeSku, "quantity", "2", "unit", "PACKAGE", "priceAmount", "15.00"),
            item("Pão Francês", "1.5", "KG", "16.00"));

    // 4) Purchase 2 days ago (inside 7D and 30D, no budget):
    // Coffee 1 * 16.90 = 16.90 + Milk 2 * 5.25 = 10.50 -> Total 27.40
    String noBudgetPurchaseId =
        completeAt(
            shopper,
            null,
            twoDaysAgo,
            Map.of("skuId", coffeeSku, "quantity", "1", "unit", "PACKAGE", "priceAmount", "16.90"),
            Map.of("skuId", milkSku, "quantity", "2", "unit", "PACKAGE", "priceAmount", "5.25"));

    // Other user completes an expensive purchase that must not leak into shopper's summary or
    // receipts
    String otherPurchaseId =
        completeAt(
            otherUser,
            "500.00",
            twoDaysAgo,
            Map.of(
                "skuId", coffeeSku, "quantity", "10", "unit", "PACKAGE", "priceAmount", "99.00"));

    // Check receipt details: one within budget, one over budget, one without budget, no store
    // fields
    Json withinReceipt = get("/api/purchases/" + withinBudgetPurchaseId, shopper);
    assertThat(withinReceipt.status()).isEqualTo(HttpStatus.OK);
    assertThat(withinReceipt.string("totalAmount")).isEqualTo("47.80");
    assertThat(withinReceipt.string("budgetResult.status")).isEqualTo("WITHIN_BUDGET");
    assertThat(withinReceipt.at("budgetResult.overBudget")).isEqualTo(false);
    assertThat(withinReceipt.string("budgetResult.amount")).isEqualTo("72.20");
    assertThat(withinReceipt.list("categoryComposition")).hasSize(2);
    assertThat(withinReceipt.string("categoryComposition.1.categoryName")).isEqualTo("Milk");
    assertThat(withinReceipt.string("categoryComposition.1.categoryPath"))
        .isEqualTo("Dairy & Deli > Milk");
    assertThat(withinReceipt.body()).doesNotContainKeys("storeId", "storeName");

    Json overReceipt = get("/api/purchases/" + overBudgetPurchaseId, shopper);
    assertThat(overReceipt.status()).isEqualTo(HttpStatus.OK);
    assertThat(overReceipt.string("totalAmount")).isEqualTo("54.00");
    assertThat(overReceipt.string("budgetResult.status")).isEqualTo("OVER_BUDGET");
    assertThat(overReceipt.at("budgetResult.overBudget")).isEqualTo(true);
    assertThat(overReceipt.string("budgetResult.amount")).isEqualTo("4.00");
    assertThat(overReceipt.string("categoryComposition.0.categoryName")).isEqualTo("Coffee & Tea");
    assertThat(overReceipt.string("categoryComposition.0.amount")).isEqualTo("30.00");
    assertThat(overReceipt.string("categoryComposition.1.categoryName")).isEqualTo("Uncategorized");
    assertThat(overReceipt.at("categoryComposition.1.uncategorized")).isEqualTo(true);
    assertThat(overReceipt.string("categoryComposition.1.amount")).isEqualTo("24.00");

    Json noBudgetReceipt = get("/api/purchases/" + noBudgetPurchaseId, shopper);
    assertThat(noBudgetReceipt.at("budgetResult")).isNull();
    assertThat(oldPurchaseId).isNotBlank();

    // Period filtering on GET /api/purchases
    assertThat(get("/api/purchases?period=7D", shopper).at("total")).isEqualTo(1);
    Json list30d = get("/api/purchases?period=30D", shopper);
    assertThat(list30d.at("total")).isEqualTo(2);
    assertThat(list30d.list("items.0.categoryComposition")).isNotEmpty();
    assertThat(list30d.string("items.1.budgetResult.status")).isEqualTo("OVER_BUDGET");
    assertThat(get("/api/purchases?period=3M", shopper).at("total")).isEqualTo(3);
    assertThat(get("/api/purchases?period=6M", shopper).at("total")).isEqualTo(4);
    assertThat(get("/api/purchases?period=1Y", shopper).at("total")).isEqualTo(4);

    String explicitFrom = twelveDaysAgo.atZone(RECIFE).toLocalDate().minusDays(1).toString();
    String explicitTo = twoDaysAgo.atZone(RECIFE).toLocalDate().toString();
    assertThat(
            get("/api/purchases?from=" + explicitFrom + "&to=" + explicitTo, shopper).at("total"))
        .isEqualTo(2);

    // Summary for 30D: 54.00 + 27.40 = 81.40 (2 purchases, 4 items, avg 40.70)
    // Previous 30D: 47.80 -> +33.60 (+70.29%, INCREASED)
    Json summary30d = get("/api/purchases/summary?period=30D", shopper);
    assertThat(summary30d.status()).isEqualTo(HttpStatus.OK);
    assertThat(summary30d.string("totalSpent")).isEqualTo("81.40");
    assertThat(summary30d.string("averagePerPurchase")).isEqualTo("40.70");
    assertThat(summary30d.at("purchaseCount")).isEqualTo(2);
    assertThat(summary30d.at("totalItems")).isEqualTo(4);
    assertThat(summary30d.string("changeFromPreviousPeriod.previousTotalSpent")).isEqualTo("47.80");
    assertThat(summary30d.string("changeFromPreviousPeriod.differenceAmount")).isEqualTo("33.60");
    assertThat(summary30d.string("changeFromPreviousPeriod.changePercent")).isEqualTo("70.29");
    assertThat(summary30d.string("changeFromPreviousPeriod.direction")).isEqualTo("INCREASED");

    // Monthly series has 6 entries, oldest month is fiveMonthsAgo's YearMonth ("9.00")
    assertThat(summary30d.list("monthlySeries")).hasSize(6);
    String oldestMonthExpected = YearMonth.from(fiveMonthsAgo.atZone(RECIFE)).toString();
    assertThat(summary30d.string("monthlySeries.0.month")).isEqualTo(oldestMonthExpected);
    assertThat(summary30d.string("monthlySeries.0.totalSpent")).isEqualTo("9.00");

    // Rule-based insights: Coffee & Tea (46.90), Uncategorized (24.00), Milk (10.50);
    // Coffee increased from 15.00 to 16.90 in 30D (+1.90, +12.67%)
    assertThat(summary30d.list("insights.topCategories")).hasSize(3);
    assertThat(summary30d.string("insights.topCategories.0.categoryName"))
        .isEqualTo("Coffee & Tea");
    assertThat(summary30d.string("insights.topCategories.1.categoryName"))
        .isEqualTo("Uncategorized");
    assertThat(summary30d.string("insights.topCategories.2.categoryName")).isEqualTo("Milk");
    assertThat(summary30d.string("insights.largestPriceIncrease.skuId")).isEqualTo(coffeeSku);
    assertThat(summary30d.string("insights.largestPriceIncrease.earlierPriceAmount"))
        .isEqualTo("15.00");
    assertThat(summary30d.string("insights.largestPriceIncrease.laterPriceAmount"))
        .isEqualTo("16.90");
    assertThat(summary30d.string("insights.largestPriceIncrease.increaseAmount")).isEqualTo("1.90");
    assertThat(summary30d.string("insights.largestPriceIncrease.increasePercent"))
        .isEqualTo("12.67");
    assertThat(summary30d.string("insights.largestPriceIncrease.earlierObservedAt")).isNotBlank();
    assertThat(summary30d.string("insights.largestPriceIncrease.laterObservedAt")).isNotBlank();

    // Another user's data returns 404 on receipt lookup
    Json forbiddenReceipt = get("/api/purchases/" + otherPurchaseId, shopper);
    assertThat(forbiddenReceipt.status()).isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(forbiddenReceipt.code()).isEqualTo("PURCHASE_NOT_FOUND");

    // OpenAPI contract includes new paths and schemas
    Json openApi = get("/api", null);
    assertThat(openApi.status()).isEqualTo(HttpStatus.OK);
    assertThat(openApi.map("paths"))
        .containsKeys("/api/purchases", "/api/purchases/summary", "/api/purchases/spending-series");
    assertThat(openApi.map("components.schemas"))
        .containsKeys(
            "PurchaseHistorySummary",
            "PurchaseSpendingSeries",
            "SpendingBucket",
            "PurchaseBudgetResult",
            "PurchaseCategoryShare",
            "PriceIncreaseInsight");
  }

  @Test
  void providesAdaptiveSpendingSeriesAcrossGranularityBandsAndRecifeTimeZone() {
    TestUser shopper = registerUser();
    TestUser otherUser = registerUser();

    // Empty period returns zero-filled buckets and enoughData=false
    Json emptySeries = get("/api/purchases/spending-series?period=7D", shopper);
    assertThat(emptySeries.status()).isEqualTo(HttpStatus.OK);
    assertThat(emptySeries.string("timeZone")).isEqualTo("America/Recife");
    assertThat(emptySeries.string("granularity")).isEqualTo("DAY");
    assertThat(emptySeries.string("currency")).isEqualTo("BRL");
    assertThat(emptySeries.at("enoughData")).isEqualTo(false);
    assertThat(emptySeries.string("totalSpent")).isEqualTo("0.00");
    assertThat(emptySeries.string("averagePerBucket")).isEqualTo("0.00");
    assertThat(emptySeries.list("buckets")).hasSize(7);

    // 1) Custom range matching the exact 3-month WEEK example in #43: 2026-08-11 .. 2026-11-10
    // First week (Tue 2026-08-11 .. Sun 2026-08-16, partial=true): 2 purchases totaling 210.30
    completeAt(
        shopper,
        null,
        ZonedDateTime.of(2026, 8, 11, 14, 0, 0, 0, RECIFE).toInstant(),
        item("Compra 1", "1", "PACKAGE", "110.30"));
    completeAt(
        shopper,
        null,
        ZonedDateTime.of(2026, 8, 15, 10, 0, 0, 0, RECIFE).toInstant(),
        item("Compra 2", "1", "PACKAGE", "100.00"));

    // Late-evening purchase on 2026-11-10 at 22:00 in America/Recife (which is 2026-11-11T01:00:00Z
    // in UTC): must land in 2026-11-10's local day and match /api/purchases/summary!
    completeAt(
        shopper,
        null,
        ZonedDateTime.of(2026, 11, 10, 22, 0, 0, 0, RECIFE).toInstant(),
        item("Compra Noite", "1", "PACKAGE", "1622.10"));

    // Another user's purchase in the same window must never be counted
    completeAt(
        otherUser,
        null,
        ZonedDateTime.of(2026, 11, 10, 12, 0, 0, 0, RECIFE).toInstant(),
        item("Compra Outro Usuario", "1", "PACKAGE", "999.00"));

    // Test WEEK granularity (15..120 days): custom range 2026-08-11 .. 2026-11-10 (92 days)
    Json weekSeries = get("/api/purchases/spending-series?from=2026-08-11&to=2026-11-10", shopper);
    Json weekSummary = get("/api/purchases/summary?from=2026-08-11&to=2026-11-10", shopper);
    assertThat(weekSeries.status()).isEqualTo(HttpStatus.OK);
    assertThat(weekSeries.string("from")).isEqualTo("2026-08-11");
    assertThat(weekSeries.string("to")).isEqualTo("2026-11-10");
    assertThat(weekSeries.string("timeZone")).isEqualTo("America/Recife");
    assertThat(weekSeries.string("granularity")).isEqualTo("WEEK");
    assertThat(weekSeries.string("currency")).isEqualTo("BRL");
    assertThat(weekSeries.at("enoughData")).isEqualTo(true);
    assertThat(weekSeries.string("totalSpent")).isEqualTo("1832.40");
    assertThat(weekSeries.string("totalSpent")).isEqualTo(weekSummary.string("totalSpent"));
    assertThat(weekSeries.string("averagePerBucket")).isEqualTo("140.95");
    assertThat(weekSeries.list("buckets")).hasSize(13);
    assertThat(sumBucketTotals(weekSeries)).isEqualByComparingTo("1832.40");

    // First bucket: partial=true (Tuesday to Sunday)
    assertThat(weekSeries.string("buckets.0.start")).isEqualTo("2026-08-11");
    assertThat(weekSeries.string("buckets.0.end")).isEqualTo("2026-08-16");
    assertThat(weekSeries.at("buckets.0.partial")).isEqualTo(true);
    assertThat(weekSeries.string("buckets.0.totalSpent")).isEqualTo("210.30");
    assertThat(weekSeries.at("buckets.0.purchaseCount")).isEqualTo(2);

    // Interior bucket: partial=false, zero-filled
    assertThat(weekSeries.string("buckets.1.start")).isEqualTo("2026-08-17");
    assertThat(weekSeries.string("buckets.1.end")).isEqualTo("2026-08-23");
    assertThat(weekSeries.at("buckets.1.partial")).isEqualTo(false);
    assertThat(weekSeries.string("buckets.1.totalSpent")).isEqualTo("0.00");
    assertThat(weekSeries.at("buckets.1.purchaseCount")).isEqualTo(0);

    // Last bucket: partial=true (Monday to Tuesday), includes the 22:00 Recife purchase
    assertThat(weekSeries.string("buckets.12.start")).isEqualTo("2026-11-09");
    assertThat(weekSeries.string("buckets.12.end")).isEqualTo("2026-11-10");
    assertThat(weekSeries.at("buckets.12.partial")).isEqualTo(true);
    assertThat(weekSeries.string("buckets.12.totalSpent")).isEqualTo("1622.10");
    assertThat(weekSeries.at("buckets.12.purchaseCount")).isEqualTo(1);

    // Test DAY granularity (<= 14 days): 2026-11-01 .. 2026-11-14 (14 days)
    // Verify the 22:00 America/Recife purchase on 2026-11-10 lands in the 2026-11-10 bucket
    // (index 9), NOT in 2026-11-11 (index 10)!
    Json daySeries = get("/api/purchases/spending-series?from=2026-11-01&to=2026-11-14", shopper);
    Json daySummary = get("/api/purchases/summary?from=2026-11-01&to=2026-11-14", shopper);
    assertThat(daySeries.status()).isEqualTo(HttpStatus.OK);
    assertThat(daySeries.string("granularity")).isEqualTo("DAY");
    assertThat(daySeries.at("enoughData")).isEqualTo(false); // only 1 purchase in this 14-day range
    assertThat(daySeries.list("buckets")).hasSize(14);
    assertThat(daySeries.string("buckets.9.start")).isEqualTo("2026-11-10");
    assertThat(daySeries.string("buckets.9.end")).isEqualTo("2026-11-10");
    assertThat(daySeries.at("buckets.9.partial")).isEqualTo(false);
    assertThat(daySeries.string("buckets.9.totalSpent")).isEqualTo("1622.10");
    assertThat(daySeries.at("buckets.9.purchaseCount")).isEqualTo(1);
    assertThat(daySeries.string("buckets.10.start")).isEqualTo("2026-11-11");
    assertThat(daySeries.string("buckets.10.totalSpent")).isEqualTo("0.00");
    assertThat(daySeries.string("totalSpent")).isEqualTo(daySummary.string("totalSpent"));
    assertThat(sumBucketTotals(daySeries)).isEqualByComparingTo("1622.10");

    // Test MONTH granularity (> 120 days): 2026-05-11 .. 2026-11-10 (184 days, 7 calendar months)
    Json monthSeries = get("/api/purchases/spending-series?from=2026-05-11&to=2026-11-10", shopper);
    Json monthSummary = get("/api/purchases/summary?from=2026-05-11&to=2026-11-10", shopper);
    assertThat(monthSeries.status()).isEqualTo(HttpStatus.OK);
    assertThat(monthSeries.string("granularity")).isEqualTo("MONTH");
    assertThat(monthSeries.at("enoughData")).isEqualTo(true);
    assertThat(monthSeries.list("buckets")).hasSize(7);
    assertThat(monthSeries.string("buckets.0.start")).isEqualTo("2026-05-11");
    assertThat(monthSeries.string("buckets.0.end")).isEqualTo("2026-05-31");
    assertThat(monthSeries.at("buckets.0.partial")).isEqualTo(true);
    assertThat(monthSeries.at("buckets.1.partial")).isEqualTo(false);
    assertThat(monthSeries.string("buckets.3.start")).isEqualTo("2026-08-01");
    assertThat(monthSeries.string("buckets.3.end")).isEqualTo("2026-08-31");
    assertThat(monthSeries.at("buckets.3.partial")).isEqualTo(false);
    assertThat(monthSeries.string("buckets.3.totalSpent")).isEqualTo("210.30");
    assertThat(monthSeries.string("buckets.6.start")).isEqualTo("2026-11-01");
    assertThat(monthSeries.string("buckets.6.end")).isEqualTo("2026-11-10");
    assertThat(monthSeries.at("buckets.6.partial")).isEqualTo(true);
    assertThat(monthSeries.string("buckets.6.totalSpent")).isEqualTo("1622.10");
    assertThat(monthSeries.string("totalSpent")).isEqualTo(monthSummary.string("totalSpent"));
    assertThat(sumBucketTotals(monthSeries)).isEqualByComparingTo("1832.40");

    // Also verify all presets (7D, 30D, 3M, 6M, 1Y) match /api/purchases/summary totals
    for (String preset : List.of("7D", "30D", "3M", "6M", "1Y")) {
      LocalDate todayRecife = LocalDate.now(RECIFE);
      completeAt(
          shopper,
          null,
          todayRecife.atTime(11, 0).atZone(RECIFE).toInstant(),
          item("Compra Hoje " + preset, "1", "PACKAGE", "10.00"));
      Json presetSeries = get("/api/purchases/spending-series?period=" + preset, shopper);
      Json presetSummary = get("/api/purchases/summary?period=" + preset, shopper);
      assertThat(presetSeries.status()).isEqualTo(HttpStatus.OK);
      assertThat(presetSeries.string("totalSpent")).isEqualTo(presetSummary.string("totalSpent"));
      assertThat(sumBucketTotals(presetSeries))
          .isEqualByComparingTo(presetSeries.string("totalSpent"));
    }
  }

  @Test
  void rejectsInvalidFiltersAndUnauthenticatedRequests() {
    TestUser shopper = registerUser();

    // 401 Unauthorized without bearer token
    assertThat(get("/api/purchases", null).status()).isEqualTo(HttpStatus.UNAUTHORIZED);
    assertThat(get("/api/purchases/summary", null).status()).isEqualTo(HttpStatus.UNAUTHORIZED);
    assertThat(get("/api/purchases/spending-series", null).status())
        .isEqualTo(HttpStatus.UNAUTHORIZED);
    assertThat(get("/api/purchases/" + UUID.randomUUID(), null).status())
        .isEqualTo(HttpStatus.UNAUTHORIZED);

    // 400 Validation failures on period / explicit dates
    for (String badQuery :
        List.of(
            "?period=2W",
            "?period=7D&from=2026-10-01&to=2026-10-07",
            "?from=2026-10-01",
            "?to=2026-10-07",
            "?from=2026-10-15&to=2026-10-01",
            "?from=not-a-date&to=2026-10-07")) {
      Json listErr = get("/api/purchases" + badQuery, shopper);
      assertThat(listErr.status()).isEqualTo(HttpStatus.BAD_REQUEST);
      assertThat(listErr.code()).isEqualTo("INVALID_PERIOD");

      Json summaryErr = get("/api/purchases/summary" + badQuery, shopper);
      assertThat(summaryErr.status()).isEqualTo(HttpStatus.BAD_REQUEST);
      assertThat(summaryErr.code()).isEqualTo("INVALID_PERIOD");

      Json seriesErr = get("/api/purchases/spending-series" + badQuery, shopper);
      assertThat(seriesErr.status()).isEqualTo(HttpStatus.BAD_REQUEST);
      assertThat(seriesErr.code()).isEqualTo("INVALID_PERIOD");
    }

    // Custom range producing more than 60 buckets returns 400 INVALID_PERIOD
    Json oversizedSeries =
        get("/api/purchases/spending-series?from=2020-01-01&to=2026-01-01", shopper);
    assertThat(oversizedSeries.status()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(oversizedSeries.code()).isEqualTo("INVALID_PERIOD");
  }

  private static BigDecimal sumBucketTotals(Json series) {
    BigDecimal sum = BigDecimal.ZERO.setScale(2);
    List<Object> buckets = series.list("buckets");
    for (int i = 0; i < buckets.size(); i++) {
      sum = sum.add(new BigDecimal(series.string("buckets." + i + ".totalSpent")));
    }
    return sum;
  }

  @SafeVarargs
  private String completeAt(
      TestUser user, String budget, Instant completedAt, Map<String, Object>... lines) {
    String sessionId = startSession(user, budget);
    for (Map<String, Object> line : lines) {
      assertThat(post("/api/shopping-sessions/" + sessionId + "/cart-items", line, user).status())
          .isEqualTo(HttpStatus.CREATED);
    }
    Json completed = post("/api/shopping-sessions/" + sessionId + "/complete", null, user);
    assertThat(completed.status()).isEqualTo(HttpStatus.CREATED);
    UUID purchaseId = UUID.fromString(completed.string("id"));
    jdbc.sql("UPDATE purchases SET completed_at = :at, created_at = :at WHERE id = :id")
        .param("at", completedAt.atOffset(ZoneOffset.UTC))
        .param("id", purchaseId)
        .update();
    jdbc.sql("UPDATE shopping_sessions SET completed_at = :at WHERE id = :id")
        .param("at", completedAt.atOffset(ZoneOffset.UTC))
        .param("id", UUID.fromString(sessionId))
        .update();
    return purchaseId.toString();
  }
}
