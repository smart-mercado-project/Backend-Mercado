package com.mercado.backend.unit;

import com.mercado.backend.measurement.application.MeasurementUnitCatalog;
import com.mercado.backend.measurement.application.Unit;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** The seeded reference units, with the same ids and factors as the V2 migration. */
final class Units {
  static final Unit G = unit("10000000-0000-0000-0000-000000000001", "G", "g", "MASS", "1");
  static final Unit KG = unit("10000000-0000-0000-0000-000000000002", "KG", "kg", "MASS", "1000");
  static final Unit ML = unit("10000000-0000-0000-0000-000000000003", "ML", "ml", "VOLUME", "1");
  static final Unit L = unit("10000000-0000-0000-0000-000000000004", "L", "L", "VOLUME", "1000");
  static final Unit M = unit("10000000-0000-0000-0000-000000000005", "M", "m", "LENGTH", "1");
  static final Unit CM = unit("10000000-0000-0000-0000-000000000006", "CM", "cm", "LENGTH", "0.01");
  static final Unit UNIT = unit("10000000-0000-0000-0000-000000000007", "UNIT", "un", "COUNT", "1");
  static final Unit PACKAGE =
      unit("10000000-0000-0000-0000-000000000008", "PACKAGE", "pacote", "PACKAGE_COUNT", "1");
  static final Unit WASH =
      unit("10000000-0000-0000-0000-000000000009", "WASH", "lavagem", "WASH", "1");
  static final Unit SERVING =
      unit("10000000-0000-0000-0000-000000000010", "SERVING", "porção", "SERVING", "1");

  static final MeasurementUnitCatalog CATALOG =
      MeasurementUnitCatalog.of(List.of(G, KG, ML, L, M, CM, UNIT, PACKAGE, WASH, SERVING));

  private Units() {}

  private static Unit unit(String id, String code, String symbol, String dimension, String factor) {
    return new Unit(UUID.fromString(id), code, symbol, dimension, new BigDecimal(factor), true);
  }
}
