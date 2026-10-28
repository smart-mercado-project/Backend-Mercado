package com.mercado.backend.flows;

import static org.assertj.core.api.Assertions.assertThat;

import com.mercado.backend.support.FakeCatalogTestSupport;
import com.mercado.backend.support.FakeProductCatalogProvider;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * End-to-end HTTP flow tests for US17 (UC021) and US22: Smart History overview summary, monthly
 * series, rule-based insights, period filtering, and digital receipts.
 */
class PurchaseHistorySummaryFlowTest extends FakeCatalogTestSupport {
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

    // Anchor around the middle of the current UTC day/month so relative windows are deterministic
    ZonedDateTime nowUtc = Instant.now().atZone(ZoneOffset.UTC).truncatedTo(ChronoUnit.SECONDS);
    Instant fiveMonthsAgo = nowUtc.minusMonths(5).withDayOfMonth(10).withHour(12).toInstant();
    Instant fortyDaysAgo = nowUtc.minusDays(40).toInstant();
    Instant twelveDaysAgo = nowUtc.minusDays(12).toInstant();
    Instant twoDaysAgo = nowUtc.minusDays(2).toInstant();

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

    String explicitFrom = twelveDaysAgo.minus(1, ChronoUnit.DAYS).toString().substring(0, 10);
    String explicitTo = twoDaysAgo.toString().substring(0, 10);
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
    String oldestMonthExpected = YearMonth.from(fiveMonthsAgo.atZone(ZoneOffset.UTC)).toString();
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
    assertThat(openApi.map("paths")).containsKeys("/api/purchases", "/api/purchases/summary");
    assertThat(openApi.map("components.schemas"))
        .containsKeys(
            "PurchaseHistorySummary",
            "PurchaseBudgetResult",
            "PurchaseCategoryShare",
            "PriceIncreaseInsight");
  }

  @Test
  void rejectsInvalidFiltersAndUnauthenticatedRequests() {
    TestUser shopper = registerUser();

    // 401 Unauthorized without bearer token
    assertThat(get("/api/purchases", null).status()).isEqualTo(HttpStatus.UNAUTHORIZED);
    assertThat(get("/api/purchases/summary", null).status()).isEqualTo(HttpStatus.UNAUTHORIZED);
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
    }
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
