package com.mercado.backend.history.application;

import com.mercado.backend.history.model.Purchase;
import com.mercado.backend.history.model.PurchaseLine;
import com.mercado.backend.history.repository.PurchaseLineRepository;
import com.mercado.backend.history.repository.PurchaseRepository;
import com.mercado.backend.measurement.application.MeasurementUnitCatalog;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Computes the Smart History overview for the authenticated shopper: period totals, change against
 * the preceding period of equal length, a 6-month UTC spending series, and rule-based insights,
 * derived solely from stored purchases and purchase lines.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PurchaseHistorySummaryService {
  public static final int MONTHLY_SERIES_MONTHS = 6;
  public static final int TOP_CATEGORIES_LIMIT = 3;
  public static final String DEFAULT_CURRENCY = "BRL";

  private final PurchaseRepository purchases;
  private final PurchaseLineRepository lines;
  private final MeasurementUnitCatalog units;
  private final Clock clock;

  public PurchaseHistorySummaryView summarize(UUID userId, String period, String from, String to) {
    HistoryPeriod resolved =
        HistoryPeriod.resolveOrDefault(period, from, to, HistoryPeriod.Preset.LAST_30_DAYS, clock);

    YearMonth anchorMonth = resolved.anchorMonth();
    YearMonth firstMonth = anchorMonth.minusMonths(MONTHLY_SERIES_MONTHS - 1L);
    ZoneId zone = resolved.timeZone();
    Instant seriesStart = firstMonth.atDay(1).atStartOfDay(zone).toInstant();
    Instant seriesEndExclusive = anchorMonth.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant();

    Instant queryStart =
        resolved.previousStartInclusive().isBefore(seriesStart)
            ? resolved.previousStartInclusive()
            : seriesStart;
    Instant queryEnd =
        resolved.endExclusive().isAfter(seriesEndExclusive)
            ? resolved.endExclusive()
            : seriesEndExclusive;

    List<Purchase> allPurchases =
        purchases.findAllByUserIdAndCompletedAtRange(userId, queryStart, queryEnd);
    Map<UUID, List<PurchaseLine>> linesByPurchase = loadLines(allPurchases);

    List<Purchase> currentPurchases =
        allPurchases.stream().filter(p -> resolved.contains(p.getCompletedAt())).toList();
    List<Purchase> previousPurchases =
        allPurchases.stream().filter(p -> resolved.previousContains(p.getCompletedAt())).toList();

    List<PurchaseLine> currentLines = collectLines(currentPurchases, linesByPurchase);
    List<PurchaseLine> previousLines = collectLines(previousPurchases, linesByPurchase);

    BigDecimal totalSpent = PurchaseAnalytics.sumLineTotals(currentLines);
    BigDecimal previousTotalSpent = PurchaseAnalytics.sumLineTotals(previousLines);
    long purchaseCount = currentPurchases.size();
    long totalItems = currentLines.size();
    BigDecimal averagePerPurchase = PurchaseAnalytics.average(totalSpent, purchaseCount);
    PurchaseHistorySummaryView.PeriodChange change =
        PurchaseAnalytics.periodChange(totalSpent, previousTotalSpent);

    List<PurchaseHistorySummaryView.MonthlySpend> monthlySeries =
        buildMonthlySeries(
            firstMonth, zone, resolved.endExclusive(), allPurchases, linesByPurchase);

    List<PurchaseView.CategoryShare> topCategories =
        PurchaseAnalytics.categoryComposition(currentLines, totalSpent).stream()
            .limit(TOP_CATEGORIES_LIMIT)
            .toList();

    PurchaseHistorySummaryView.PriceIncreaseInsight largestPriceIncrease =
        PurchaseAnalytics.largestPriceIncrease(currentPurchases, linesByPurchase, units)
            .orElse(null);

    String currency = resolveCurrency(currentPurchases, allPurchases);

    return new PurchaseHistorySummaryView(
        new PurchaseHistorySummaryView.PeriodWindow(
            resolved.preset().code(),
            resolved.startInclusive(),
            resolved.displayEnd(),
            resolved.previousStartInclusive(),
            resolved.previousDisplayEnd()),
        currency,
        totalSpent,
        averagePerPurchase,
        purchaseCount,
        totalItems,
        change,
        monthlySeries,
        new PurchaseHistorySummaryView.Insights(change, topCategories, largestPriceIncrease));
  }

  private Map<UUID, List<PurchaseLine>> loadLines(List<Purchase> foundPurchases) {
    if (foundPurchases.isEmpty()) {
      return Map.of();
    }
    List<UUID> ids = foundPurchases.stream().map(Purchase::getId).toList();
    Map<UUID, List<PurchaseLine>> grouped = new LinkedHashMap<>();
    for (PurchaseLine line : lines.findByPurchaseIdInOrderByNameSnapshotAscIdAsc(ids)) {
      grouped.computeIfAbsent(line.getPurchaseId(), ignored -> new ArrayList<>()).add(line);
    }
    return grouped;
  }

  private static List<PurchaseLine> collectLines(
      List<Purchase> selectedPurchases, Map<UUID, List<PurchaseLine>> linesByPurchase) {
    List<PurchaseLine> collected = new ArrayList<>();
    for (Purchase purchase : selectedPurchases) {
      collected.addAll(linesByPurchase.getOrDefault(purchase.getId(), List.of()));
    }
    return collected;
  }

  private static List<PurchaseHistorySummaryView.MonthlySpend> buildMonthlySeries(
      YearMonth firstMonth,
      ZoneId zone,
      Instant capEndExclusive,
      List<Purchase> allPurchases,
      Map<UUID, List<PurchaseLine>> linesByPurchase) {
    List<PurchaseHistorySummaryView.MonthlySpend> series = new ArrayList<>(MONTHLY_SERIES_MONTHS);
    for (int i = 0; i < MONTHLY_SERIES_MONTHS; i++) {
      YearMonth month = firstMonth.plusMonths(i);
      Instant monthStart = month.atDay(1).atStartOfDay(zone).toInstant();
      Instant nextMonthStart = month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant();
      Instant effectiveEnd =
          capEndExclusive.isBefore(nextMonthStart) ? capEndExclusive : nextMonthStart;

      List<Purchase> monthPurchases =
          effectiveEnd.isAfter(monthStart)
              ? allPurchases.stream()
                  .filter(
                      p ->
                          !p.getCompletedAt().isBefore(monthStart)
                              && p.getCompletedAt().isBefore(effectiveEnd))
                  .toList()
              : List.of();
      List<PurchaseLine> monthLines = collectLines(monthPurchases, linesByPurchase);
      series.add(
          new PurchaseHistorySummaryView.MonthlySpend(
              month.toString(),
              PurchaseAnalytics.sumLineTotals(monthLines),
              monthPurchases.size(),
              monthLines.size()));
    }
    return series;
  }

  private static String resolveCurrency(
      List<Purchase> currentPurchases, List<Purchase> allPurchases) {
    if (!currentPurchases.isEmpty()) {
      return currentPurchases.getLast().getCurrency();
    }
    if (!allPurchases.isEmpty()) {
      return allPurchases.getLast().getCurrency();
    }
    return DEFAULT_CURRENCY;
  }
}
