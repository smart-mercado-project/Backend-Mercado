package com.mercado.backend.measurement.application;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * In-memory catalog of the reference units. Units are seeded reference data, so they are loaded
 * once on first use and never change while the application runs.
 */
public class MeasurementUnitCatalog {
  private final Supplier<List<Unit>> loader;
  private volatile Map<String, Unit> byCode;
  private volatile Map<UUID, Unit> byId;

  public MeasurementUnitCatalog(Supplier<List<Unit>> loader) {
    this.loader = loader;
  }

  public static MeasurementUnitCatalog of(List<Unit> units) {
    return new MeasurementUnitCatalog(() -> units);
  }

  /** Returns the active unit with this code or fails with UNKNOWN_UNIT. */
  public Unit require(String code) {
    return findByCode(code).orElseThrow(() -> new UnknownUnitException(code));
  }

  public Optional<Unit> findByCode(String code) {
    if (code == null) {
      return Optional.empty();
    }
    return Optional.ofNullable(codes().get(code.trim().toUpperCase(Locale.ROOT)))
        .filter(Unit::active);
  }

  /** Resolves a stored unit id, including inactive units used by older records. */
  public Unit byId(UUID id) {
    Unit unit = ids().get(id);
    if (unit == null) {
      throw new IllegalStateException("Unknown measurement unit id " + id);
    }
    return unit;
  }

  public List<Unit> active() {
    return codes().values().stream()
        .filter(Unit::active)
        .sorted(Comparator.comparing(Unit::dimension).thenComparing(Unit::factorToBase))
        .toList();
  }

  private Map<String, Unit> codes() {
    load();
    return byCode;
  }

  private Map<UUID, Unit> ids() {
    load();
    return byId;
  }

  private void load() {
    if (byCode == null) {
      synchronized (this) {
        if (byCode == null) {
          List<Unit> units = loader.get();
          byId =
              units.stream().collect(Collectors.toUnmodifiableMap(Unit::id, Function.identity()));
          byCode =
              units.stream().collect(Collectors.toUnmodifiableMap(Unit::code, Function.identity()));
        }
      }
    }
  }
}
