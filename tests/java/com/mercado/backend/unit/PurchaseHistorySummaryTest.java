package com.mercado.backend.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.mercado.backend.common.application.InvalidOperationException;
import com.mercado.backend.history.api.HistoryApiMapper;
import com.mercado.backend.history.api.HistoryDtos;
import com.mercado.backend.history.application.HistoryPeriod;
import com.mercado.backend.history.application.PurchaseAnalytics;
import com.mercado.backend.history.application.PurchaseHistorySummaryService;
import com.mercado.backend.history.application.PurchaseHistorySummaryView;
import com.mercado.backend.history.application.PurchaseQueryService;
import com.mercado.backend.history.application.PurchaseSpendingSeriesService;
import com.mercado.backend.history.application.PurchaseView;
import com.mercado.backend.history.application.PurchaseViews;
import com.mercado.backend.history.model.Purchase;
import com.mercado.backend.history.model.PurchaseLine;
import com.mercado.backend.history.repository.PurchaseLineRepository;
import com.mercado.backend.history.repository.PurchaseRepository;
import com.mercado.backend.shopping.application.CartPricing;
import com.mercado.backend.shopping.model.CartItem;
import com.mercado.backend.shopping.model.CartItemDetails;
import com.mercado.backend.shopping.model.CartPriceSource;
import com.mercado.backend.shopping.model.EntryMethod;
import com.mercado.backend.shopping.model.ShoppingSession;
import com.mercado.backend.shopping.repository.SessionListItemRepository;
import com.mercado.backend.shopping.repository.ShoppingSessionRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

class PurchaseHistorySummaryTest {
  private static final ZoneId RECIFE = ZoneId.of("America/Recife");
  private static final Instant FIXED_NOW = Instant.parse("2026-10-27T12:00:00Z");
  private static final Clock FIXED_CLOCK = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
  private static final Clock RECIFE_CLOCK =
      Clock.fixed(Instant.parse("2026-11-10T18:00:00Z"), RECIFE);
  private static final CartPricing PRICING = new CartPricing(Units.CATALOG);
  private static final HistoryApiMapper MAPPER = new HistoryApiMapper();

  private static final UUID COFFEE_CATEGORY_ID =
      UUID.fromString("20000000-0000-0000-0000-000000000001");
  private static final UUID MILK_CATEGORY_ID =
      UUID.fromString("20000000-0000-0000-0000-000000000002");
  private static final UUID GRAINS_CATEGORY_ID =
      UUID.fromString("20000000-0000-0000-0000-000000000003");
  private static final UUID CLEANING_CATEGORY_ID =
      UUID.fromString("20000000-0000-0000-0000-000000000004");

  @Test
  void resolvesPresetAndExplicitDatePeriodsWithEqualLengthPreviousWindowInClockTimeZone() {
    HistoryPeriod sevenDays =
        HistoryPeriod.resolveOrDefault(
            "7d", null, null, HistoryPeriod.Preset.LAST_30_DAYS, FIXED_CLOCK);
    assertThat(sevenDays.preset()).isEqualTo(HistoryPeriod.Preset.LAST_7_DAYS);
    assertThat(sevenDays.fromDate()).isEqualTo(LocalDate.of(2026, 10, 21));
    assertThat(sevenDays.toDate()).isEqualTo(LocalDate.of(2026, 10, 27));
    assertThat(sevenDays.startInclusive()).isEqualTo(Instant.parse("2026-10-21T00:00:00Z"));
    assertThat(sevenDays.endExclusive()).isEqualTo(Instant.parse("2026-10-28T00:00:00Z"));
    assertThat(sevenDays.displayEnd()).isEqualTo(Instant.parse("2026-10-27T23:59:59.999999Z"));
    assertThat(sevenDays.previousStartInclusive()).isEqualTo(Instant.parse("2026-10-14T00:00:00Z"));
    assertThat(sevenDays.previousEndExclusive()).isEqualTo(Instant.parse("2026-10-21T00:00:00Z"));
    assertThat(sevenDays.contains(FIXED_NOW)).isTrue();
    assertThat(sevenDays.contains(Instant.parse("2026-10-21T00:00:00Z"))).isTrue();
    assertThat(sevenDays.previousContains(Instant.parse("2026-10-21T00:00:00Z"))).isFalse();

    for (String preset : List.of("30D", "3M", "6M", "1Y")) {
      HistoryPeriod resolved =
          HistoryPeriod.resolveOrDefault(
              preset, null, null, HistoryPeriod.Preset.LAST_30_DAYS, FIXED_CLOCK);
      Duration currentLength = Duration.between(resolved.startInclusive(), resolved.endExclusive());
      Duration previousLength =
          Duration.between(resolved.previousStartInclusive(), resolved.previousEndExclusive());
      assertThat(previousLength).isEqualTo(currentLength);
    }

    HistoryPeriod calendarDates =
        HistoryPeriod.resolveOrDefault(
            null, "2026-10-01", "2026-10-31", HistoryPeriod.Preset.LAST_30_DAYS, FIXED_CLOCK);
    assertThat(calendarDates.preset()).isEqualTo(HistoryPeriod.Preset.CUSTOM);
    assertThat(calendarDates.startInclusive()).isEqualTo(Instant.parse("2026-10-01T00:00:00Z"));
    assertThat(calendarDates.endExclusive()).isEqualTo(Instant.parse("2026-11-01T00:00:00Z"));
    assertThat(calendarDates.displayEnd()).isEqualTo(Instant.parse("2026-10-31T23:59:59.999999Z"));
    assertThat(calendarDates.anchorMonth()).isEqualTo(YearMonth.of(2026, 10));
    assertThat(
            Duration.between(
                calendarDates.previousStartInclusive(), calendarDates.previousEndExclusive()))
        .isEqualTo(Duration.ofDays(31));

    // Round-trip display bounds back into explicit timestamp parameters
    HistoryPeriod roundTripped =
        HistoryPeriod.resolveOrDefault(
            null,
            calendarDates.startInclusive().toString(),
            calendarDates.displayEnd().toString(),
            HistoryPeriod.Preset.LAST_30_DAYS,
            FIXED_CLOCK);
    assertThat(roundTripped.startInclusive()).isEqualTo(calendarDates.startInclusive());
    assertThat(roundTripped.endExclusive()).isEqualTo(calendarDates.endExclusive());
  }

  @Test
  void rejectsInvalidPeriodAndDateCombinations() {
    assertInvalidPeriod("2W", null, null);
    assertInvalidPeriod("   ", null, null);
    assertInvalidPeriod("7D", "2026-10-01", "2026-10-07");
    assertInvalidPeriod(null, "2026-10-01", null);
    assertInvalidPeriod(null, null, "2026-10-07");
    assertInvalidPeriod(null, "not-a-date", "2026-10-07");
    assertInvalidPeriod(null, "2026-10-10", "2026-10-01");
    assertInvalidPeriod(null, "2026-10-10T15:00:00Z", "2026-10-10T14:59:59Z");
  }

  @Test
  void emptyPeriodsReturnZerosAndSixEmptyMonthsWithoutErrors() {
    UUID userId = UUID.randomUUID();
    Fixture fixture = new Fixture(FIXED_CLOCK);

    PurchaseHistorySummaryView summary =
        fixture.summaryService.summarize(userId, "30D", null, null);
    HistoryDtos.PurchaseHistorySummaryResponse dto = MAPPER.toResponse(summary);

    assertThat(dto.currency()).isEqualTo("BRL");
    assertThat(dto.totalSpent()).isEqualTo("0.00");
    assertThat(dto.averagePerPurchase()).isEqualTo("0.00");
    assertThat(dto.purchaseCount()).isZero();
    assertThat(dto.totalItems()).isZero();
    assertThat(dto.changeFromPreviousPeriod().currentTotalSpent()).isEqualTo("0.00");
    assertThat(dto.changeFromPreviousPeriod().previousTotalSpent()).isEqualTo("0.00");
    assertThat(dto.changeFromPreviousPeriod().differenceAmount()).isEqualTo("0.00");
    assertThat(dto.changeFromPreviousPeriod().changePercent()).isNull();
    assertThat(dto.changeFromPreviousPeriod().direction()).isEqualTo("UNCHANGED");

    assertThat(dto.monthlySeries())
        .extracting(HistoryDtos.MonthlySpendResponse::month)
        .containsExactly("2026-05", "2026-06", "2026-07", "2026-08", "2026-09", "2026-10");
    assertThat(dto.monthlySeries())
        .allSatisfy(
            month -> {
              assertThat(month.totalSpent()).isEqualTo("0.00");
              assertThat(month.purchaseCount()).isZero();
              assertThat(month.totalItems()).isZero();
            });

    assertThat(dto.insights().topCategories()).isEmpty();
    assertThat(dto.insights().largestPriceIncrease()).isNull();
  }

  @Test
  void computesPeriodTotalsPreviousChangeSixMonthSeriesReceiptsAndInsightsFromPurchaseLines() {
    UUID userId = UUID.randomUUID();
    UUID otherUserId = UUID.randomUUID();
    UUID coffeeSkuId = UUID.randomUUID();
    UUID milkSkuId = UUID.randomUUID();

    Fixture fixture = new Fixture(FIXED_CLOCK);

    // 1) May 2026 (5 months ago): 1 purchase, R$ 40.00 (Grains)
    fixture.recordPurchase(
        userId,
        new BigDecimal("50.00"),
        Instant.parse("2026-05-15T10:00:00Z"),
        new LineSpec(
            null,
            "Arroz Branco",
            "Tio João",
            "1",
            Units.KG.id(),
            "2",
            Units.PACKAGE.id(),
            "20.00",
            Units.PACKAGE.id(),
            GRAINS_CATEGORY_ID,
            "Rice, Beans & Grains",
            "Pantry > Rice, Beans & Grains"));

    // 2) September 2026 (40 days ago -> inside previous 30D window): within budget!
    Purchase withinBudgetPurchase =
        fixture.recordPurchase(
            userId,
            new BigDecimal("120.00"),
            Instant.parse("2026-09-17T12:00:00Z"),
            new LineSpec(
                coffeeSkuId,
                "Café Pilão",
                "Pilão",
                "500",
                Units.G.id(),
                "2",
                Units.PACKAGE.id(),
                "13.90",
                Units.PACKAGE.id(),
                COFFEE_CATEGORY_ID,
                "Coffee & Tea",
                "Pantry > Coffee & Tea"),
            new LineSpec(
                milkSkuId,
                "Leite Integral",
                "Itambé",
                "1",
                Units.L.id(),
                "4",
                Units.PACKAGE.id(),
                "5.00",
                Units.PACKAGE.id(),
                MILK_CATEGORY_ID,
                "Milk",
                "Dairy & Eggs > Milk"));

    // 3) October 15, 2026 (12 days ago -> inside current 30D, outside 7D): over budget!
    Purchase overBudgetPurchase =
        fixture.recordPurchase(
            userId,
            new BigDecimal("50.00"),
            Instant.parse("2026-10-15T12:00:00Z"),
            new LineSpec(
                coffeeSkuId,
                "Café Pilão",
                "Pilão",
                "500",
                Units.G.id(),
                "2",
                Units.PACKAGE.id(),
                "15.00",
                Units.PACKAGE.id(),
                COFFEE_CATEGORY_ID,
                "Coffee & Tea",
                "Pantry > Coffee & Tea"),
            new LineSpec(
                null,
                "Pão Francês",
                null,
                null,
                null,
                "1.5",
                Units.KG.id(),
                "16.00",
                Units.KG.id(),
                null,
                null,
                null));

    // 4) October 25, 2026 (2 days ago -> inside both 7D and 30D): no budget
    fixture.recordPurchase(
        userId,
        null,
        Instant.parse("2026-10-25T12:00:00Z"),
        new LineSpec(
            coffeeSkuId,
            "Café Pilão",
            "Pilão",
            "500",
            Units.G.id(),
            "1",
            Units.PACKAGE.id(),
            "16.90",
            Units.PACKAGE.id(),
            COFFEE_CATEGORY_ID,
            "Coffee & Tea",
            "Pantry > Coffee & Tea"),
        new LineSpec(
            milkSkuId,
            "Leite Integral",
            "Itambé",
            "1",
            Units.L.id(),
            "2",
            Units.PACKAGE.id(),
            "5.25",
            Units.PACKAGE.id(),
            MILK_CATEGORY_ID,
            "Milk",
            "Dairy & Eggs > Milk"),
        new LineSpec(
            null,
            "Detergente",
            "Ypê",
            "500",
            Units.ML.id(),
            "1",
            Units.PACKAGE.id(),
            "8.00",
            Units.PACKAGE.id(),
            CLEANING_CATEGORY_ID,
            "Dishwashing",
            "Cleaning > Dishwashing"));

    // Another user's purchase in October must never be counted
    fixture.recordPurchase(
        otherUserId,
        new BigDecimal("500.00"),
        Instant.parse("2026-10-26T10:00:00Z"),
        new LineSpec(
            coffeeSkuId,
            "Café Pilão",
            "Pilão",
            "500",
            Units.G.id(),
            "10",
            Units.PACKAGE.id(),
            "99.00",
            Units.PACKAGE.id(),
            COFFEE_CATEGORY_ID,
            "Coffee & Tea",
            "Pantry > Coffee & Tea"));

    // Verify 30D summary: current = 54.00 + 35.40 = 89.40 (2 purchases, 5 lines, avg 44.70)
    // previous 30D = 47.80 -> diff +41.60 (+87.03%)
    HistoryDtos.PurchaseHistorySummaryResponse summary30d =
        MAPPER.toResponse(fixture.summaryService.summarize(userId, "30D", null, null));
    assertThat(summary30d.period().preset()).isEqualTo("30D");
    assertThat(summary30d.totalSpent()).isEqualTo("89.40");
    assertThat(summary30d.averagePerPurchase()).isEqualTo("44.70");
    assertThat(summary30d.purchaseCount()).isEqualTo(2);
    assertThat(summary30d.totalItems()).isEqualTo(5);
    assertThat(summary30d.changeFromPreviousPeriod().previousTotalSpent()).isEqualTo("47.80");
    assertThat(summary30d.changeFromPreviousPeriod().differenceAmount()).isEqualTo("41.60");
    assertThat(summary30d.changeFromPreviousPeriod().changePercent()).isEqualTo("87.03");
    assertThat(summary30d.changeFromPreviousPeriod().direction()).isEqualTo("INCREASED");

    // Monthly series for last 6 months (2026-05 .. 2026-10)
    assertThat(summary30d.monthlySeries())
        .extracting(HistoryDtos.MonthlySpendResponse::month)
        .containsExactly("2026-05", "2026-06", "2026-07", "2026-08", "2026-09", "2026-10");
    assertThat(summary30d.monthlySeries())
        .extracting(HistoryDtos.MonthlySpendResponse::totalSpent)
        .containsExactly("40.00", "0.00", "0.00", "0.00", "47.80", "89.40");

    // Insights in 30D: top 3 categories out of 4
    assertThat(summary30d.insights().topCategories()).hasSize(3);
    assertThat(summary30d.insights().topCategories().get(0).categoryName())
        .isEqualTo("Coffee & Tea");
    assertThat(summary30d.insights().topCategories().get(0).amount()).isEqualTo("46.90");
    assertThat(summary30d.insights().topCategories().get(0).sharePercent()).isEqualTo("52.46");
    assertThat(summary30d.insights().topCategories().get(1).categoryName())
        .isEqualTo("Uncategorized");
    assertThat(summary30d.insights().topCategories().get(1).uncategorized()).isTrue();
    assertThat(summary30d.insights().topCategories().get(1).amount()).isEqualTo("24.00");
    assertThat(summary30d.insights().topCategories().get(2).categoryName()).isEqualTo("Milk");
    assertThat(summary30d.insights().topCategories().get(2).amount()).isEqualTo("10.50");

    // Largest price increase in 30D: Coffee went 15.00 -> 16.90 (+1.90, +12.67%)
    assertThat(summary30d.insights().largestPriceIncrease()).isNotNull();
    assertThat(summary30d.insights().largestPriceIncrease().skuId()).isEqualTo(coffeeSkuId);
    assertThat(summary30d.insights().largestPriceIncrease().earlierPriceAmount())
        .isEqualTo("15.00");
    assertThat(summary30d.insights().largestPriceIncrease().laterPriceAmount()).isEqualTo("16.90");
    assertThat(summary30d.insights().largestPriceIncrease().increaseAmount()).isEqualTo("1.90");
    assertThat(summary30d.insights().largestPriceIncrease().increasePercent()).isEqualTo("12.67");

    // Verify 7D summary: current = 35.40, previous 7D = 54.00 -> DECREASED by -18.60 (-34.44%)
    HistoryDtos.PurchaseHistorySummaryResponse summary7d =
        MAPPER.toResponse(fixture.summaryService.summarize(userId, "7D", null, null));
    assertThat(summary7d.totalSpent()).isEqualTo("35.40");
    assertThat(summary7d.changeFromPreviousPeriod().previousTotalSpent()).isEqualTo("54.00");
    assertThat(summary7d.changeFromPreviousPeriod().differenceAmount()).isEqualTo("-18.60");
    assertThat(summary7d.changeFromPreviousPeriod().changePercent()).isEqualTo("-34.44");
    assertThat(summary7d.changeFromPreviousPeriod().direction()).isEqualTo("DECREASED");
    assertThat(summary7d.insights().largestPriceIncrease()).isNull();

    // Verify 6M summary: Coffee went 13.90 (Sep) -> 16.90 (Oct) = +3.00 (+21.58%), beating Milk
    HistoryDtos.PurchaseHistorySummaryResponse summary6m =
        MAPPER.toResponse(fixture.summaryService.summarize(userId, "6M", null, null));
    assertThat(summary6m.totalSpent()).isEqualTo("177.20");
    assertThat(summary6m.insights().largestPriceIncrease().skuId()).isEqualTo(coffeeSkuId);
    assertThat(summary6m.insights().largestPriceIncrease().earlierPriceAmount()).isEqualTo("13.90");
    assertThat(summary6m.insights().largestPriceIncrease().laterPriceAmount()).isEqualTo("16.90");
    assertThat(summary6m.insights().largestPriceIncrease().increaseAmount()).isEqualTo("3.00");
    assertThat(summary6m.insights().largestPriceIncrease().increasePercent()).isEqualTo("21.58");

    // Verify digital receipts (within budget, over budget, no budget, category composition)
    PurchaseQueryService.PurchasePage allReceipts =
        fixture.queryService.list(userId, "1Y", null, null, 0, 20);
    assertThat(allReceipts.total()).isEqualTo(4);

    HistoryDtos.PurchaseResponse noBudgetReceipt = MAPPER.toResponse(allReceipts.items().get(0));
    assertThat(noBudgetReceipt.budgetResult()).isNull();
    assertThat(noBudgetReceipt.categoryComposition()).hasSize(3);

    HistoryDtos.PurchaseResponse overReceipt =
        MAPPER.toResponse(fixture.queryService.get(userId, overBudgetPurchase.getId()));
    assertThat(overReceipt.budgetResult().status()).isEqualTo("OVER_BUDGET");
    assertThat(overReceipt.budgetResult().overBudget()).isTrue();
    assertThat(overReceipt.budgetResult().amount()).isEqualTo("4.00");
    assertThat(overReceipt.categoryComposition())
        .extracting(HistoryDtos.CategoryShareResponse::categoryName)
        .containsExactly("Coffee & Tea", "Uncategorized");

    HistoryDtos.PurchaseResponse withinReceipt =
        MAPPER.toResponse(fixture.queryService.get(userId, withinBudgetPurchase.getId()));
    assertThat(withinReceipt.budgetResult().status()).isEqualTo("WITHIN_BUDGET");
    assertThat(withinReceipt.budgetResult().overBudget()).isFalse();
    assertThat(withinReceipt.budgetResult().amount()).isEqualTo("72.20");
  }

  @Test
  void computesSpendingSeriesAcrossGranularityBandsPartialBucketsAndRecifeTimeZone() {
    UUID userId = UUID.randomUUID();
    Fixture fixture = new Fixture(RECIFE_CLOCK);

    // 1) Purchase on 2026-08-11 at 14:00 Recife (17:00Z): R$ 110.30
    fixture.recordPurchase(
        userId,
        null,
        Instant.parse("2026-08-11T17:00:00Z"),
        new LineSpec(
            null,
            "Compra Feira",
            null,
            null,
            null,
            "1",
            Units.PACKAGE.id(),
            "110.30",
            Units.PACKAGE.id(),
            null,
            null,
            null));

    // 2) Purchase on 2026-08-15 at 10:00 Recife (13:00Z): R$ 100.00 -> first week total = 210.30
    fixture.recordPurchase(
        userId,
        null,
        Instant.parse("2026-08-15T13:00:00Z"),
        new LineSpec(
            null,
            "Compra Mercado",
            null,
            null,
            null,
            "1",
            Units.PACKAGE.id(),
            "100.00",
            Units.PACKAGE.id(),
            null,
            null,
            null));

    // 3) Late-evening purchase on 2026-11-10 at 22:00 America/Recife (which is 2026-11-11T01:00:00Z
    // in UTC): must land on 2026-11-10 in America/Recife and match summary total!
    fixture.recordPurchase(
        userId,
        null,
        Instant.parse("2026-11-11T01:00:00Z"),
        new LineSpec(
            null,
            "Compra Noite",
            null,
            null,
            null,
            "1",
            Units.PACKAGE.id(),
            "1622.10",
            Units.PACKAGE.id(),
            null,
            null,
            null));

    // 3M preset on 2026-11-10 in America/Recife -> 2026-08-11..2026-11-10 (92 days -> WEEK, 13
    // buckets)
    HistoryDtos.SpendingSeriesResponse series3m =
        MAPPER.toResponse(fixture.spendingSeriesService.series(userId, "3M", null, null));
    HistoryDtos.PurchaseHistorySummaryResponse summary3m =
        MAPPER.toResponse(fixture.summaryService.summarize(userId, "3M", null, null));

    assertThat(series3m.from()).isEqualTo(LocalDate.of(2026, 8, 11));
    assertThat(series3m.to()).isEqualTo(LocalDate.of(2026, 11, 10));
    assertThat(series3m.timeZone()).isEqualTo("America/Recife");
    assertThat(series3m.granularity()).isEqualTo("WEEK");
    assertThat(series3m.currency()).isEqualTo("BRL");
    assertThat(series3m.enoughData()).isTrue();
    assertThat(series3m.totalSpent()).isEqualTo("1832.40");
    assertThat(series3m.totalSpent()).isEqualTo(summary3m.totalSpent());
    assertThat(series3m.averagePerBucket()).isEqualTo("130.89");
    assertThat(series3m.buckets()).hasSize(14);

    // First bucket (Tue Aug 11 .. Sun Aug 16) is partial with 2 purchases totaling 210.30
    HistoryDtos.SpendingBucketResponse firstBucket = series3m.buckets().getFirst();
    assertThat(firstBucket.start()).isEqualTo(LocalDate.of(2026, 8, 11));
    assertThat(firstBucket.end()).isEqualTo(LocalDate.of(2026, 8, 16));
    assertThat(firstBucket.partial()).isTrue();
    assertThat(firstBucket.totalSpent()).isEqualTo("210.30");
    assertThat(firstBucket.purchaseCount()).isEqualTo(2);

    // Interior buckets (Mon..Sun) are not partial and zero-filled when empty
    HistoryDtos.SpendingBucketResponse secondBucket = series3m.buckets().get(1);
    assertThat(secondBucket.start()).isEqualTo(LocalDate.of(2026, 8, 17));
    assertThat(secondBucket.end()).isEqualTo(LocalDate.of(2026, 8, 23));
    assertThat(secondBucket.partial()).isFalse();
    assertThat(secondBucket.totalSpent()).isEqualTo("0.00");
    assertThat(secondBucket.purchaseCount()).isZero();

    // Last bucket (Mon Nov 09 .. Tue Nov 10) is partial and holds the 22:00 Recife purchase
    HistoryDtos.SpendingBucketResponse lastBucket = series3m.buckets().getLast();
    assertThat(lastBucket.start()).isEqualTo(LocalDate.of(2026, 11, 9));
    assertThat(lastBucket.end()).isEqualTo(LocalDate.of(2026, 11, 10));
    assertThat(lastBucket.partial()).isTrue();
    assertThat(lastBucket.totalSpent()).isEqualTo("1622.10");
    assertThat(lastBucket.purchaseCount()).isEqualTo(1);

    // 7D preset -> DAY granularity (7 daily buckets, partial = false, enoughData = false with 1
    // purchase)
    HistoryDtos.SpendingSeriesResponse series7d =
        MAPPER.toResponse(fixture.spendingSeriesService.series(userId, "7D", null, null));
    HistoryDtos.PurchaseHistorySummaryResponse summary7d =
        MAPPER.toResponse(fixture.summaryService.summarize(userId, "7D", null, null));
    assertThat(series7d.granularity()).isEqualTo("DAY");
    assertThat(series7d.enoughData()).isFalse();
    assertThat(series7d.buckets()).hasSize(7);
    assertThat(series7d.buckets()).allSatisfy(b -> assertThat(b.partial()).isFalse());
    assertThat(series7d.buckets().getLast().start()).isEqualTo(LocalDate.of(2026, 11, 10));
    assertThat(series7d.buckets().getLast().totalSpent()).isEqualTo("1622.10");
    assertThat(series7d.totalSpent()).isEqualTo(summary7d.totalSpent());

    // 6M preset -> MONTH granularity (> 120 days, partial first & last months)
    HistoryDtos.SpendingSeriesResponse series6m =
        MAPPER.toResponse(fixture.spendingSeriesService.series(userId, "6M", null, null));
    HistoryDtos.PurchaseHistorySummaryResponse summary6m =
        MAPPER.toResponse(fixture.summaryService.summarize(userId, "6M", null, null));
    assertThat(series6m.granularity()).isEqualTo("MONTH");
    assertThat(series6m.enoughData()).isTrue();
    assertThat(series6m.buckets()).hasSize(7);
    assertThat(series6m.buckets().getFirst().start()).isEqualTo(LocalDate.of(2026, 5, 11));
    assertThat(series6m.buckets().getFirst().end()).isEqualTo(LocalDate.of(2026, 5, 31));
    assertThat(series6m.buckets().getFirst().partial()).isTrue();
    assertThat(series6m.buckets().get(1).partial()).isFalse();
    assertThat(series6m.buckets().getLast().start()).isEqualTo(LocalDate.of(2026, 11, 1));
    assertThat(series6m.buckets().getLast().end()).isEqualTo(LocalDate.of(2026, 11, 10));
    assertThat(series6m.buckets().getLast().partial()).isTrue();
    assertThat(series6m.totalSpent()).isEqualTo(summary6m.totalSpent());

    // Custom range exceeding 60 buckets (> 60 months) throws 400 INVALID_PERIOD
    assertThatThrownBy(
            () -> fixture.spendingSeriesService.series(userId, null, "2020-01-01", "2026-01-01"))
        .isInstanceOf(InvalidOperationException.class)
        .extracting(ex -> ((InvalidOperationException) ex).code())
        .isEqualTo("INVALID_PERIOD");
  }

  @Test
  void exactBudgetIsReportedAsWithinBudgetWithZeroDifference() {
    PurchaseView.BudgetResult exact =
        PurchaseAnalytics.budgetResult(new BigDecimal("100.00"), new BigDecimal("100.00"));
    assertThat(exact.status()).isEqualTo(PurchaseView.BudgetStatus.WITHIN_BUDGET);
    assertThat(exact.overBudget()).isFalse();
    assertThat(exact.amount()).isEqualByComparingTo("0.00");
  }

  private static void assertInvalidPeriod(String period, String from, String to) {
    assertThatThrownBy(
            () ->
                HistoryPeriod.resolveOrDefault(
                    period, from, to, HistoryPeriod.Preset.LAST_30_DAYS, FIXED_CLOCK))
        .isInstanceOf(InvalidOperationException.class)
        .extracting(ex -> ((InvalidOperationException) ex).code())
        .isEqualTo("INVALID_PERIOD");
  }

  private record LineSpec(
      UUID skuId,
      String name,
      String brand,
      String pkgQty,
      UUID pkgUnitId,
      String qty,
      UUID qtyUnitId,
      String price,
      UUID priceUnitId,
      UUID categoryId,
      String categoryName,
      String categoryPath) {}

  private static final class Fixture {
    private final List<Purchase> storedPurchases = new ArrayList<>();
    private final List<PurchaseLine> storedLines = new ArrayList<>();
    private final List<ShoppingSession> storedSessions = new ArrayList<>();
    private final PurchaseHistorySummaryService summaryService;
    private final PurchaseSpendingSeriesService spendingSeriesService;
    private final PurchaseQueryService queryService;

    private Fixture(Clock clock) {
      PurchaseRepository purchaseRepo = mock(PurchaseRepository.class);
      PurchaseLineRepository lineRepo = mock(PurchaseLineRepository.class);
      ShoppingSessionRepository sessionRepo = mock(ShoppingSessionRepository.class);
      SessionListItemRepository checklistRepo = mock(SessionListItemRepository.class);

      when(purchaseRepo.findAllByUserIdAndCompletedAtRange(any(), any(), any()))
          .thenAnswer(
              inv -> {
                UUID uid = inv.getArgument(0);
                Instant start = inv.getArgument(1);
                Instant end = inv.getArgument(2);
                return storedPurchases.stream()
                    .filter(p -> p.getUserId().equals(uid))
                    .filter(
                        p ->
                            !p.getCompletedAt().isBefore(start) && p.getCompletedAt().isBefore(end))
                    .sorted(
                        Comparator.comparing(Purchase::getCompletedAt)
                            .thenComparing(Purchase::getId))
                    .toList();
              });

      when(purchaseRepo.findByUserIdAndCompletedAtRange(any(), any(), any(), any()))
          .thenAnswer(
              inv -> {
                UUID uid = inv.getArgument(0);
                Instant start = inv.getArgument(1);
                Instant end = inv.getArgument(2);
                Pageable pageable = inv.getArgument(3);
                List<Purchase> matching =
                    storedPurchases.stream()
                        .filter(p -> p.getUserId().equals(uid))
                        .filter(
                            p ->
                                !p.getCompletedAt().isBefore(start)
                                    && p.getCompletedAt().isBefore(end))
                        .sorted(
                            Comparator.comparing(Purchase::getCompletedAt)
                                .reversed()
                                .thenComparing(Comparator.comparing(Purchase::getId).reversed()))
                        .toList();
                return new PageImpl<>(matching, pageable, matching.size());
              });

      when(purchaseRepo.findByIdAndUserId(any(), any()))
          .thenAnswer(
              inv -> {
                UUID pid = inv.getArgument(0);
                UUID uid = inv.getArgument(1);
                return storedPurchases.stream()
                    .filter(p -> p.getId().equals(pid) && p.getUserId().equals(uid))
                    .findFirst();
              });

      when(lineRepo.findByPurchaseIdInOrderByNameSnapshotAscIdAsc(any()))
          .thenAnswer(
              inv -> {
                List<UUID> ids = List.copyOf(inv.getArgument(0));
                return storedLines.stream()
                    .filter(l -> ids.contains(l.getPurchaseId()))
                    .sorted(
                        Comparator.comparing(PurchaseLine::getNameSnapshot)
                            .thenComparing(PurchaseLine::getId))
                    .toList();
              });

      when(lineRepo.findByPurchaseIdOrderByNameSnapshotAscIdAsc(any()))
          .thenAnswer(
              inv -> {
                UUID pid = inv.getArgument(0);
                return storedLines.stream()
                    .filter(l -> l.getPurchaseId().equals(pid))
                    .sorted(
                        Comparator.comparing(PurchaseLine::getNameSnapshot)
                            .thenComparing(PurchaseLine::getId))
                    .toList();
              });

      when(sessionRepo.findAllById(any()))
          .thenAnswer(
              inv -> {
                Iterable<UUID> ids = inv.getArgument(0);
                List<UUID> idList = new ArrayList<>();
                ids.forEach(idList::add);
                return storedSessions.stream().filter(s -> idList.contains(s.getId())).toList();
              });

      when(sessionRepo.findById(any()))
          .thenAnswer(
              inv -> {
                UUID sid = inv.getArgument(0);
                return storedSessions.stream().filter(s -> s.getId().equals(sid)).findFirst();
              });

      when(checklistRepo.findByShoppingSessionIdOrderByPositionIndexSnapshotAscIdAsc(any()))
          .thenReturn(List.of());

      PurchaseViews views = new PurchaseViews(Units.CATALOG, checklistRepo, sessionRepo);
      this.summaryService =
          new PurchaseHistorySummaryService(purchaseRepo, lineRepo, Units.CATALOG, clock);
      this.spendingSeriesService = new PurchaseSpendingSeriesService(purchaseRepo, lineRepo, clock);
      this.queryService =
          new PurchaseQueryService(purchaseRepo, lineRepo, sessionRepo, views, clock);
    }

    private Purchase recordPurchase(
        UUID userId, BigDecimal budget, Instant completedAt, LineSpec... specs) {
      ShoppingSession session =
          ShoppingSession.start(null, userId, budget, null, null, completedAt);
      session.complete(completedAt);
      storedSessions.add(session);

      List<CartItem> items = new ArrayList<>();
      List<BigDecimal> totals = new ArrayList<>();
      for (LineSpec spec : specs) {
        CartItemDetails details =
            new CartItemDetails(
                spec.skuId(),
                spec.name(),
                spec.brand(),
                null,
                spec.pkgQty() == null ? null : new BigDecimal(spec.pkgQty()),
                spec.pkgUnitId(),
                new BigDecimal(spec.qty()),
                spec.qtyUnitId(),
                new BigDecimal(spec.price()),
                spec.priceUnitId());
        CartItem item =
            CartItem.create(
                null,
                session.getId(),
                null,
                details,
                null,
                EntryMethod.MANUAL,
                CartPriceSource.MANUAL,
                completedAt);
        items.add(item);
        totals.add(PRICING.lineTotal(details));
      }

      BigDecimal purchaseTotal =
          totals.stream().reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
      Purchase purchase =
          Purchase.complete(
              userId, session.getId(), null, "BRL", budget, purchaseTotal, completedAt);
      storedPurchases.add(purchase);

      for (int i = 0; i < specs.length; i++) {
        LineSpec spec = specs[i];
        storedLines.add(
            PurchaseLine.fromCartItem(
                purchase.getId(),
                items.get(i),
                totals.get(i),
                spec.categoryId(),
                spec.categoryName(),
                spec.categoryPath()));
      }
      return purchase;
    }
  }
}
