package com.mercado.backend.history.application;

import com.mercado.backend.common.application.InvalidOperationException;
import com.mercado.backend.history.model.Purchase;
import com.mercado.backend.history.model.PurchaseLine;
import com.mercado.backend.history.repository.PurchaseLineRepository;
import com.mercado.backend.history.repository.PurchaseRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Computes the adaptive spending-over-time series for the Smart History chart ({@code GET
 * /api/purchases/spending-series}).
 *
 * <p>Granularity is selected automatically by range length in the configured application time zone
 * (up to 14 days: {@code DAY}; 15 to 120 days: {@code WEEK} Monday–Sunday; over 120 days: {@code
 * MONTH}). Every bucket in the range is returned, zero-filled when empty, and the chart {@code
 * totalSpent} matches {@code GET /api/purchases/summary} for the same range.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PurchaseSpendingSeriesService {
  public static final int MAX_BUCKETS = 60;
  public static final long DAY_GRANULARITY_MAX_DAYS = 14;
  public static final long WEEK_GRANULARITY_MAX_DAYS = 120;
  public static final int MIN_PURCHASES_FOR_ENOUGH_DATA = 2;
  public static final String DEFAULT_CURRENCY = "BRL";

  private final PurchaseRepository purchases;
  private final PurchaseLineRepository lines;
  private final Clock clock;

  public PurchaseSpendingSeriesView series(UUID userId, String period, String from, String to) {
    HistoryPeriod resolved =
        HistoryPeriod.resolveOrDefault(period, from, to, HistoryPeriod.Preset.LAST_30_DAYS, clock);

    LocalDate fromDate = resolved.fromDate();
    LocalDate toDate = resolved.toDate();
    ZoneId zone = resolved.timeZone();

    long totalDays = ChronoUnit.DAYS.between(fromDate, toDate) + 1;
    PurchaseSpendingSeriesView.Granularity granularity = selectGranularity(totalDays);
    List<BucketWindow> windows = buildBucketWindows(fromDate, toDate, granularity);

    if (windows.size() > MAX_BUCKETS) {
      throw new InvalidOperationException(
          "INVALID_PERIOD",
          "Invalid period",
          "The requested date range produces "
              + windows.size()
              + " buckets, which exceeds the maximum of "
              + MAX_BUCKETS
              + ".");
    }

    List<Purchase> rangePurchases =
        purchases.findAllByUserIdAndCompletedAtRange(
            userId, resolved.startInclusive(), resolved.endExclusive());
    Map<UUID, List<PurchaseLine>> linesByPurchase = loadLines(rangePurchases);

    BigDecimal[] bucketTotals = new BigDecimal[windows.size()];
    long[] bucketCounts = new long[windows.size()];
    for (int i = 0; i < windows.size(); i++) {
      bucketTotals[i] = PurchaseAnalytics.zeroMoney();
    }

    for (Purchase purchase : rangePurchases) {
      LocalDate localDate = purchase.getCompletedAt().atZone(zone).toLocalDate();
      BigDecimal purchaseTotal =
          PurchaseAnalytics.sumLineTotals(
              linesByPurchase.getOrDefault(purchase.getId(), List.of()));
      int bucketIndex = findBucketIndex(windows, localDate);
      if (bucketIndex >= 0) {
        bucketTotals[bucketIndex] = bucketTotals[bucketIndex].add(purchaseTotal);
        bucketCounts[bucketIndex]++;
      }
    }

    List<PurchaseSpendingSeriesView.Bucket> buckets = new ArrayList<>(windows.size());
    BigDecimal totalSpent = PurchaseAnalytics.zeroMoney();
    for (int i = 0; i < windows.size(); i++) {
      BucketWindow window = windows.get(i);
      totalSpent = totalSpent.add(bucketTotals[i]);
      buckets.add(
          new PurchaseSpendingSeriesView.Bucket(
              window.start(), window.end(), window.partial(), bucketTotals[i], bucketCounts[i]));
    }

    BigDecimal averagePerBucket = PurchaseAnalytics.average(totalSpent, buckets.size());
    boolean enoughData = rangePurchases.size() >= MIN_PURCHASES_FOR_ENOUGH_DATA;
    String currency =
        rangePurchases.isEmpty() ? DEFAULT_CURRENCY : rangePurchases.getLast().getCurrency();

    return new PurchaseSpendingSeriesView(
        fromDate,
        toDate,
        zone.getId(),
        granularity,
        currency,
        enoughData,
        totalSpent,
        averagePerBucket,
        buckets);
  }

  static PurchaseSpendingSeriesView.Granularity selectGranularity(long totalDays) {
    if (totalDays <= DAY_GRANULARITY_MAX_DAYS) {
      return PurchaseSpendingSeriesView.Granularity.DAY;
    }
    if (totalDays <= WEEK_GRANULARITY_MAX_DAYS) {
      return PurchaseSpendingSeriesView.Granularity.WEEK;
    }
    return PurchaseSpendingSeriesView.Granularity.MONTH;
  }

  static List<BucketWindow> buildBucketWindows(
      LocalDate fromDate, LocalDate toDate, PurchaseSpendingSeriesView.Granularity granularity) {
    List<BucketWindow> windows = new ArrayList<>();
    LocalDate cursor = fromDate;
    while (!cursor.isAfter(toDate)) {
      switch (granularity) {
        case DAY -> {
          windows.add(new BucketWindow(cursor, cursor, false));
          cursor = cursor.plusDays(1);
        }
        case WEEK -> {
          LocalDate weekSunday = cursor.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY));
          LocalDate bucketEnd = weekSunday.isBefore(toDate) ? weekSunday : toDate;
          boolean partial =
              cursor.getDayOfWeek() != DayOfWeek.MONDAY
                  || bucketEnd.getDayOfWeek() != DayOfWeek.SUNDAY;
          windows.add(new BucketWindow(cursor, bucketEnd, partial));
          cursor = bucketEnd.plusDays(1);
        }
        case MONTH -> {
          YearMonth month = YearMonth.from(cursor);
          LocalDate monthEnd = month.atEndOfMonth();
          LocalDate bucketEnd = monthEnd.isBefore(toDate) ? monthEnd : toDate;
          boolean partial = cursor.getDayOfMonth() != 1 || !bucketEnd.equals(monthEnd);
          windows.add(new BucketWindow(cursor, bucketEnd, partial));
          cursor = bucketEnd.plusDays(1);
        }
      }
    }
    return windows;
  }

  private static int findBucketIndex(List<BucketWindow> windows, LocalDate date) {
    for (int i = 0; i < windows.size(); i++) {
      BucketWindow window = windows.get(i);
      if (!date.isBefore(window.start()) && !date.isAfter(window.end())) {
        return i;
      }
    }
    return -1;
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

  record BucketWindow(LocalDate start, LocalDate end, boolean partial) {}
}
