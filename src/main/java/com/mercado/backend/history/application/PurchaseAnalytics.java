package com.mercado.backend.history.application;

import com.mercado.backend.history.model.Purchase;
import com.mercado.backend.history.model.PurchaseLine;
import com.mercado.backend.measurement.application.MeasurementUnitCatalog;
import com.mercado.backend.measurement.application.Unit;
import com.mercado.backend.measurement.application.UnitConverter;
import com.mercado.backend.shopping.application.CartMoneyCalculator;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Pure {@link BigDecimal} derivations over immutable {@link Purchase} and {@link PurchaseLine}
 * snapshots. Nothing computed here is persisted.
 */
public final class PurchaseAnalytics {
  public static final String UNCATEGORIZED_NAME = "Uncategorized";
  private static final String UNCATEGORIZED_KEY = "uncategorized";
  private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
  private static final int SCALE = 2;
  private static final RoundingMode ROUNDING = RoundingMode.HALF_UP;

  private PurchaseAnalytics() {}

  public static BigDecimal zeroMoney() {
    return BigDecimal.ZERO.setScale(SCALE, ROUNDING);
  }

  public static BigDecimal sumLineTotals(Collection<PurchaseLine> lines) {
    return CartMoneyCalculator.purchaseTotal(
        lines.stream().map(PurchaseLine::getLineTotalAmount).toList());
  }

  public static BigDecimal average(BigDecimal totalSpent, long purchaseCount) {
    if (purchaseCount <= 0) {
      return BigDecimal.ZERO.setScale(SCALE, ROUNDING);
    }
    return totalSpent.divide(BigDecimal.valueOf(purchaseCount), SCALE, ROUNDING);
  }

  public static PurchaseView.BudgetResult budgetResult(
      BigDecimal budgetAmount, BigDecimal totalAmount) {
    if (budgetAmount == null) {
      return null;
    }
    boolean overBudget = totalAmount.compareTo(budgetAmount) > 0;
    BigDecimal difference =
        (overBudget ? totalAmount.subtract(budgetAmount) : budgetAmount.subtract(totalAmount))
            .setScale(SCALE, ROUNDING);
    return new PurchaseView.BudgetResult(
        overBudget
            ? PurchaseView.BudgetStatus.OVER_BUDGET
            : PurchaseView.BudgetStatus.WITHIN_BUDGET,
        overBudget,
        difference);
  }

  public static List<PurchaseView.CategoryShare> categoryComposition(
      Collection<PurchaseLine> lines, BigDecimal totalAmount) {
    if (lines.isEmpty()) {
      return List.of();
    }
    Map<String, CategoryBucket> buckets = new LinkedHashMap<>();
    for (PurchaseLine line : lines) {
      boolean uncategorized =
          line.getCategoryIdSnapshot() == null
              && (line.getCategoryNameSnapshot() == null
                  || line.getCategoryNameSnapshot().isBlank());
      String key =
          uncategorized
              ? UNCATEGORIZED_KEY
              : (line.getCategoryIdSnapshot() != null
                  ? "id:" + line.getCategoryIdSnapshot()
                  : "name:" + line.getCategoryNameSnapshot().strip().toLowerCase(Locale.ROOT));
      CategoryBucket bucket =
          buckets.computeIfAbsent(
              key,
              ignored ->
                  new CategoryBucket(
                      uncategorized ? null : line.getCategoryIdSnapshot(),
                      uncategorized ? UNCATEGORIZED_NAME : line.getCategoryNameSnapshot(),
                      uncategorized ? null : line.getCategoryPathSnapshot(),
                      uncategorized));
      bucket.add(line.getLineTotalAmount());
    }

    return buckets.values().stream()
        .map(bucket -> bucket.toShare(totalAmount))
        .sorted(
            Comparator.comparing(PurchaseView.CategoryShare::amount)
                .reversed()
                .thenComparing(PurchaseView.CategoryShare::uncategorized)
                .thenComparing(
                    PurchaseView.CategoryShare::categoryName, String.CASE_INSENSITIVE_ORDER))
        .toList();
  }

  public static PurchaseHistorySummaryView.PeriodChange periodChange(
      BigDecimal currentTotal, BigDecimal previousTotal) {
    BigDecimal current = currentTotal.setScale(SCALE, ROUNDING);
    BigDecimal previous = previousTotal.setScale(SCALE, ROUNDING);
    BigDecimal difference = current.subtract(previous).setScale(SCALE, ROUNDING);
    int cmp = difference.signum();
    PurchaseHistorySummaryView.ChangeDirection direction =
        cmp > 0
            ? PurchaseHistorySummaryView.ChangeDirection.INCREASED
            : (cmp < 0
                ? PurchaseHistorySummaryView.ChangeDirection.DECREASED
                : PurchaseHistorySummaryView.ChangeDirection.UNCHANGED);
    BigDecimal changePercent =
        previous.signum() == 0
            ? null
            : difference.multiply(HUNDRED).divide(previous, SCALE, ROUNDING);
    return new PurchaseHistorySummaryView.PeriodChange(
        current, previous, difference, changePercent, direction);
  }

  public static Optional<PurchaseHistorySummaryView.PriceIncreaseInsight> largestPriceIncrease(
      List<Purchase> chronologicalPurchases,
      Map<UUID, List<PurchaseLine>> linesByPurchase,
      MeasurementUnitCatalog units) {
    if (chronologicalPurchases.size() < 2) {
      return Optional.empty();
    }
    Map<String, List<ObservedLine>> byItem = new LinkedHashMap<>();
    for (Purchase purchase : chronologicalPurchases) {
      List<PurchaseLine> purchaseLines = linesByPurchase.getOrDefault(purchase.getId(), List.of());
      for (PurchaseLine line : purchaseLines) {
        byItem
            .computeIfAbsent(itemKey(line), ignored -> new ArrayList<>())
            .add(new ObservedLine(purchase.getId(), purchase.getCompletedAt(), line));
      }
    }

    List<PurchaseHistorySummaryView.PriceIncreaseInsight> increases = new ArrayList<>();
    for (List<ObservedLine> history : byItem.values()) {
      Set<UUID> distinctPurchases =
          history.stream().map(ObservedLine::purchaseId).collect(Collectors.toSet());
      if (distinctPurchases.size() < 2) {
        continue;
      }
      ObservedLine latest = history.getLast();
      Unit targetUnit = units.byId(latest.line().getPriceBasisUnitId());
      BigDecimal laterPrice = unitPriceIn(latest.line(), targetUnit, units);

      ObservedLine earlier =
          findEarliestCompatible(history, latest.purchaseId(), targetUnit, units);
      if (earlier == null) {
        continue;
      }
      BigDecimal earlierPrice = unitPriceIn(earlier.line(), targetUnit, units);
      BigDecimal increaseAmount = laterPrice.subtract(earlierPrice).setScale(SCALE, ROUNDING);
      if (increaseAmount.signum() <= 0) {
        continue;
      }
      BigDecimal increasePercent =
          earlierPrice.signum() == 0
              ? null
              : increaseAmount.multiply(HUNDRED).divide(earlierPrice, SCALE, ROUNDING);
      PurchaseLine ref = latest.line();
      increases.add(
          new PurchaseHistorySummaryView.PriceIncreaseInsight(
              ref.getSkuId(),
              ref.getNameSnapshot(),
              ref.getBrandSnapshot(),
              ref.getVariantSnapshot(),
              ref.getPackageQuantitySnapshot(),
              ref.getPackageUnitIdSnapshot() == null
                  ? null
                  : units.byId(ref.getPackageUnitIdSnapshot()).code(),
              targetUnit.code(),
              earlierPrice,
              earlier.observedAt(),
              laterPrice,
              latest.observedAt(),
              increaseAmount,
              increasePercent));
    }

    return increases.stream().min(PRICE_INCREASE_RANKING);
  }

  private static final Comparator<PurchaseHistorySummaryView.PriceIncreaseInsight>
      PRICE_INCREASE_RANKING =
          (a, b) -> {
            if (a.increasePercent() != null && b.increasePercent() != null) {
              int pctCmp = b.increasePercent().compareTo(a.increasePercent());
              if (pctCmp != 0) {
                return pctCmp;
              }
            } else if (a.increasePercent() != null) {
              return -1;
            } else if (b.increasePercent() != null) {
              return 1;
            }
            int amtCmp = b.increaseAmount().compareTo(a.increaseAmount());
            if (amtCmp != 0) {
              return amtCmp;
            }
            int timeCmp = b.laterObservedAt().compareTo(a.laterObservedAt());
            if (timeCmp != 0) {
              return timeCmp;
            }
            return a.name().compareToIgnoreCase(b.name());
          };

  private static ObservedLine findEarliestCompatible(
      List<ObservedLine> history,
      UUID latestPurchaseId,
      Unit targetUnit,
      MeasurementUnitCatalog units) {
    for (ObservedLine candidate : history) {
      if (candidate.purchaseId().equals(latestPurchaseId)) {
        continue;
      }
      Unit candidateUnit = units.byId(candidate.line().getPriceBasisUnitId());
      if (candidateUnit.dimension().equals(targetUnit.dimension())) {
        return candidate;
      }
    }
    return null;
  }

  private static BigDecimal unitPriceIn(
      PurchaseLine line, Unit targetUnit, MeasurementUnitCatalog units) {
    Unit basisUnit = units.byId(line.getPriceBasisUnitId());
    BigDecimal basisInTarget =
        basisUnit.id().equals(targetUnit.id())
            ? line.getPriceBasisQuantity()
            : UnitConverter.convert(line.getPriceBasisQuantity(), basisUnit, targetUnit);
    return line.getPriceAmount().divide(basisInTarget, SCALE, ROUNDING);
  }

  private static String itemKey(PurchaseLine line) {
    if (line.getSkuId() != null) {
      return "sku:" + line.getSkuId();
    }
    return "manual:"
        + line.getNameSnapshot().strip().toLowerCase(Locale.ROOT)
        + "|"
        + lowerOrEmpty(line.getBrandSnapshot())
        + "|"
        + lowerOrEmpty(line.getVariantSnapshot())
        + "|"
        + (line.getPackageQuantitySnapshot() == null
            ? ""
            : line.getPackageQuantitySnapshot().stripTrailingZeros().toPlainString())
        + "|"
        + (line.getPackageUnitIdSnapshot() == null ? "" : line.getPackageUnitIdSnapshot());
  }

  private static String lowerOrEmpty(String value) {
    return value == null ? "" : value.strip().toLowerCase(Locale.ROOT);
  }

  private static final class CategoryBucket {
    private final UUID categoryId;
    private final String categoryName;
    private final String categoryPath;
    private final boolean uncategorized;
    private int itemCount;
    private BigDecimal amount = BigDecimal.ZERO.setScale(SCALE, ROUNDING);

    private CategoryBucket(
        UUID categoryId, String categoryName, String categoryPath, boolean uncategorized) {
      this.categoryId = categoryId;
      this.categoryName = categoryName;
      this.categoryPath = categoryPath;
      this.uncategorized = uncategorized;
    }

    private void add(BigDecimal lineTotal) {
      itemCount++;
      amount = amount.add(lineTotal.setScale(SCALE, ROUNDING));
    }

    private PurchaseView.CategoryShare toShare(BigDecimal totalAmount) {
      BigDecimal sharePercent =
          totalAmount.signum() == 0
              ? BigDecimal.ZERO.setScale(SCALE, ROUNDING)
              : amount.multiply(HUNDRED).divide(totalAmount, SCALE, ROUNDING);
      return new PurchaseView.CategoryShare(
          categoryId, categoryName, categoryPath, uncategorized, itemCount, amount, sharePercent);
    }
  }

  private record ObservedLine(UUID purchaseId, Instant observedAt, PurchaseLine line) {}
}
