package com.mercado.backend.shopping.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.Objects;

/** Monetary rules shared by active-cart and purchase calculations. */
public final class CartMoneyCalculator {
  private static final int CURRENCY_SCALE = 2;
  private static final RoundingMode ROUNDING_MODE = RoundingMode.HALF_UP;

  private CartMoneyCalculator() {}

  /**
   * Calculates the outlay for a cart line. The quantity must already be converted to the unit used
   * by the price basis.
   */
  public static BigDecimal lineTotal(
      BigDecimal priceAmount, BigDecimal priceBasisQuantity, BigDecimal quantityInPriceBasisUnit) {
    Objects.requireNonNull(priceAmount, "priceAmount is required");
    Objects.requireNonNull(priceBasisQuantity, "priceBasisQuantity is required");
    Objects.requireNonNull(quantityInPriceBasisUnit, "quantityInPriceBasisUnit is required");

    if (priceAmount.signum() < 0) {
      throw new IllegalArgumentException("priceAmount cannot be negative");
    }
    if (priceBasisQuantity.signum() <= 0) {
      throw new IllegalArgumentException("priceBasisQuantity must be positive");
    }
    if (quantityInPriceBasisUnit.signum() <= 0) {
      throw new IllegalArgumentException("quantityInPriceBasisUnit must be positive");
    }

    return priceAmount
        .multiply(quantityInPriceBasisUnit)
        .divide(priceBasisQuantity, CURRENCY_SCALE, ROUNDING_MODE);
  }

  /** Sums line totals after rounding each line to the currency scale. */
  public static BigDecimal purchaseTotal(Collection<BigDecimal> lineTotals) {
    Objects.requireNonNull(lineTotals, "lineTotals is required");

    BigDecimal total = BigDecimal.ZERO.setScale(CURRENCY_SCALE);
    for (BigDecimal lineTotal : lineTotals) {
      Objects.requireNonNull(lineTotal, "line total is required");
      if (lineTotal.signum() < 0) {
        throw new IllegalArgumentException("line totals cannot be negative");
      }
      total = total.add(lineTotal.setScale(CURRENCY_SCALE, ROUNDING_MODE));
    }
    return total;
  }
}
