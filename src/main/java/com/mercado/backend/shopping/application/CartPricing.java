package com.mercado.backend.shopping.application;

import com.mercado.backend.measurement.application.ComparisonBasis;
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
 * Server-side cart arithmetic: line totals, the cart summary, and the comparable price shown next
 * to a line: per kilogram, litre, unit, metre or wash (see {@link ComparisonBasis}).
 */
@Component
public class CartPricing {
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
   * The price per comparison unit, when it can be derived reliably. In order:
   *
   * <ol>
   *   <li>a price per mass or volume is already a rate (tomatoes at R$ 7,50 the kilo);
   *   <li>otherwise the package contents decide, so a pack of 12 eggs is priced per egg and a bag
   *       of 500 g per kilo, whatever the line is bought by;
   *   <li>otherwise a price per unit, metre or wash is the rate (a mango at R$ 1,20 each).
   * </ol>
   *
   * Contents come before a count price unit because "UNIT" as a price unit means each item bought,
   * while the contents say what each holds.
   */
  public Optional<ComparablePrice> comparablePrice(CartItemDetails item) {
    Unit priceUnit = units.byId(item.priceUnitId());
    if (ComparisonBasis.isContinuous(priceUnit)) {
      return perPriceUnit(item, priceUnit);
    }
    if (item.packageQuantity() != null) {
      Unit contentUnit = units.byId(item.packageUnitId());
      Optional<Unit> target = ComparisonBasis.targetFor(contentUnit, units);
      if (target.isPresent()) {
        return perUnit(
            item.priceAmount(),
            UnitConverter.convert(item.packageQuantity(), contentUnit, target.get()),
            target.get());
      }
    }
    return perPriceUnit(item, priceUnit);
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

  private Optional<ComparablePrice> perPriceUnit(CartItemDetails item, Unit priceUnit) {
    return ComparisonBasis.targetFor(priceUnit, units)
        .flatMap(
            target ->
                perUnit(
                    item.priceAmount(),
                    UnitConverter.convert(BigDecimal.ONE, priceUnit, target),
                    target));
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

  /** A price expressed per one comparison unit: kilogram, litre, unit, metre or wash. */
  public record ComparablePrice(BigDecimal amount, String unitCode) {}
}
