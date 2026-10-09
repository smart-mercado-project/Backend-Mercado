package com.mercado.backend.shopping.application;

import com.mercado.backend.measurement.application.MeasurementUnitCatalog;
import com.mercado.backend.measurement.application.Unit;
import com.mercado.backend.measurement.application.UnitConverter;
import com.mercado.backend.shopping.model.CartItemDetails;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Server-side cart arithmetic: line totals, the cart summary, and the comparable price per kilogram
 * or litre shown next to a line.
 */
@Component
public class CartPricing {
  private static final String MASS = "MASS";
  private static final String VOLUME = "VOLUME";

  private final MeasurementUnitCatalog units;

  public CartPricing(MeasurementUnitCatalog units) {
    this.units = units;
  }

  /** price × quantity converted to the price unit, rounded HALF_UP to cents. */
  public BigDecimal lineTotal(CartItemDetails item) {
    Unit quantityUnit = units.byId(item.quantityUnitId());
    Unit priceUnit = units.byId(item.priceUnitId());
    BigDecimal quantityInPriceUnit =
        UnitConverter.convert(item.quantity(), quantityUnit, priceUnit);
    return CartMoneyCalculator.lineTotal(item.priceAmount(), BigDecimal.ONE, quantityInPriceUnit);
  }

  /**
   * Price per kilogram or litre, when it can be derived reliably: from a mass or volume price unit,
   * or from a package or unit price with mass or volume package contents.
   */
  public Optional<ComparablePrice> comparablePrice(CartItemDetails item) {
    Unit priceUnit = units.byId(item.priceUnitId());
    if (isMeasured(priceUnit)) {
      Unit target = comparisonUnit(priceUnit);
      return perUnit(
          item.priceAmount(), UnitConverter.convert(BigDecimal.ONE, priceUnit, target), target);
    }
    if (item.packageQuantity() == null) {
      return Optional.empty();
    }
    Unit contentUnit = units.byId(item.packageUnitId());
    if (!isMeasured(contentUnit)) {
      return Optional.empty();
    }
    Unit target = comparisonUnit(contentUnit);
    return perUnit(
        item.priceAmount(),
        UnitConverter.convert(item.packageQuantity(), contentUnit, target),
        target);
  }

  public CartSummaryView summarize(BigDecimal budget, Collection<BigDecimal> lineTotals) {
    BigDecimal total = CartMoneyCalculator.purchaseTotal(lineTotals);
    if (budget == null) {
      return new CartSummaryView(lineTotals.size(), total, null, null, false);
    }
    BigDecimal remaining = budget.subtract(total);
    Integer usedPercent =
        budget.signum() == 0
            ? null
            : total
                .multiply(BigDecimal.valueOf(100))
                .divide(budget, 0, RoundingMode.HALF_UP)
                .intValueExact();
    return new CartSummaryView(
        lineTotals.size(), total, remaining, usedPercent, total.compareTo(budget) > 0);
  }

  private static boolean isMeasured(Unit unit) {
    return MASS.equals(unit.dimension()) || VOLUME.equals(unit.dimension());
  }

  private Unit comparisonUnit(Unit unit) {
    return units.require(MASS.equals(unit.dimension()) ? "KG" : "L");
  }

  private static Optional<ComparablePrice> perUnit(
      BigDecimal price, BigDecimal quantityInTarget, Unit target) {
    if (quantityInTarget.signum() <= 0) {
      return Optional.empty();
    }
    return Optional.of(
        new ComparablePrice(
            price.divide(quantityInTarget, 2, RoundingMode.HALF_UP), target.code()));
  }

  /** A price expressed per one kilogram or one litre. */
  public record ComparablePrice(BigDecimal amount, String unitCode) {}
}
