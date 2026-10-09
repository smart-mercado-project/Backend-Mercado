package com.mercado.backend.measurement.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/** Converts quantities between units of the same dimension using their factors to the base unit. */
public final class UnitConverter {
  public static final int QUANTITY_SCALE = 6;

  private UnitConverter() {}

  public static BigDecimal convert(BigDecimal quantity, Unit from, Unit to) {
    Objects.requireNonNull(quantity, "quantity is required");
    if (!from.sameDimensionAs(to)) {
      throw new IncompatibleUnitsException(from, to);
    }
    if (from.code().equals(to.code())) {
      return quantity;
    }
    return quantity
        .multiply(from.factorToBase())
        .divide(to.factorToBase(), QUANTITY_SCALE, RoundingMode.HALF_UP);
  }
}
