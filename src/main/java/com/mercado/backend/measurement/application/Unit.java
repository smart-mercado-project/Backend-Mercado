package com.mercado.backend.measurement.application;

import java.math.BigDecimal;
import java.util.UUID;

/** Immutable view of a measurement unit, identified in the API by its global code. */
public record Unit(
    UUID id,
    String code,
    String symbol,
    String dimension,
    BigDecimal factorToBase,
    boolean active) {

  public boolean sameDimensionAs(Unit other) {
    return dimension.equals(other.dimension);
  }
}
