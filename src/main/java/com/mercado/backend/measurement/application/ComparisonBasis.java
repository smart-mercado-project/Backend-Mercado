package com.mercado.backend.measurement.application;

import java.util.Map;
import java.util.Optional;

/**
 * The unit a price is compared in, one per dimension: per kilogram, per litre, per unit, per metre
 * or per wash. Packages and servings have none, since neither says how much is inside.
 *
 * <p>Comparison never crosses dimensions: how many metres a roll holds is not something units know.
 */
public final class ComparisonBasis {
  private static final Map<String, String> TARGET_BY_DIMENSION =
      Map.of(
          "MASS", "KG",
          "VOLUME", "L",
          "COUNT", "UNIT",
          "LENGTH", "M",
          "WASH", "WASH");

  private ComparisonBasis() {}

  /** The unit prices in this unit's dimension are compared in, if the dimension has one. */
  public static Optional<Unit> targetFor(Unit unit, MeasurementUnitCatalog units) {
    return Optional.ofNullable(TARGET_BY_DIMENSION.get(unit.dimension())).map(units::require);
  }

  /** Mass and volume: a price per kilogram or litre is already a rate, whatever the package. */
  public static boolean isContinuous(Unit unit) {
    return "MASS".equals(unit.dimension()) || "VOLUME".equals(unit.dimension());
  }
}
