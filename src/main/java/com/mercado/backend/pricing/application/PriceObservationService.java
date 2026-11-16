package com.mercado.backend.pricing.application;

import com.mercado.backend.catalog.application.CatalogQueryService;
import com.mercado.backend.catalog.application.SkuNotFoundException;
import com.mercado.backend.catalog.application.SkuView;
import com.mercado.backend.common.application.InvalidOperationException;
import com.mercado.backend.measurement.application.MeasurementUnitCatalog;
import com.mercado.backend.measurement.application.Unit;
import com.mercado.backend.pricing.model.PriceObservation;
import com.mercado.backend.pricing.repository.PriceObservationRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Records and queries private shopper price observations for catalog SKUs without modifying any
 * active shopping session or cart.
 */
@Service
@RequiredArgsConstructor
public class PriceObservationService {
  private final CatalogQueryService catalog;
  private final PriceObservationRepository observations;
  private final MeasurementUnitCatalog units;
  private final Clock clock;

  @Transactional
  public ObservationView record(UUID userId, RecordCommand command) {
    Objects.requireNonNull(userId, "userId is required");
    if (command == null || command.skuId() == null) {
      throw new InvalidOperationException(
          "INVALID_PRICE_OBSERVATION", "Invalid price observation", "skuId is required.");
    }
    if (command.amount() == null || command.amount().signum() < 0) {
      throw new InvalidOperationException(
          "INVALID_PRICE_OBSERVATION",
          "Invalid price observation",
          "Price amount must be zero or positive.");
    }
    BigDecimal basisQuantity =
        command.basisQuantity() == null ? BigDecimal.ONE : command.basisQuantity();
    if (basisQuantity.signum() <= 0) {
      throw new InvalidOperationException(
          "INVALID_PRICE_OBSERVATION",
          "Invalid price observation",
          "Basis quantity must be positive.");
    }
    SkuView sku = catalog.findActiveSku(command.skuId()).orElseThrow(SkuNotFoundException::new);
    Unit basisUnit = resolveBasisUnit(sku, command.unit());
    Instant observedAt = command.observedAt() == null ? Instant.now(clock) : command.observedAt();

    PriceObservation saved =
        observations.save(
            PriceObservation.recordedByShopper(
                sku.id(),
                null,
                command.amount(),
                basisQuantity,
                basisUnit.id(),
                userId,
                observedAt));
    return toView(saved);
  }

  /**
   * Records several observations in one transaction: one that fails (an unknown SKU, a negative
   * price) records none, so a retry never duplicates the others.
   */
  @Transactional
  public List<ObservationView> recordAll(UUID userId, List<RecordCommand> commands) {
    return commands.stream().map(command -> record(userId, command)).toList();
  }

  @Transactional(readOnly = true)
  public List<ObservationView> list(UUID userId, UUID skuId) {
    Objects.requireNonNull(userId, "userId is required");
    List<PriceObservation> found =
        skuId == null
            ? observations.findByCreatedByUserIdOrderByObservedAtDesc(userId)
            : observations.findByCreatedByUserIdAndSkuIdOrderByObservedAtDescCreatedAtDesc(
                userId, skuId);
    return found.stream().map(this::toView).toList();
  }

  private Unit resolveBasisUnit(SkuView sku, String requestedUnit) {
    if (requestedUnit != null && !requestedUnit.isBlank()) {
      return units.require(requestedUnit);
    }
    if (sku.packageQuantity() != null) {
      return units.require("PACKAGE");
    }
    throw new InvalidOperationException(
        "INVALID_PRICE_OBSERVATION",
        "Invalid price observation",
        "Unit is required when the product does not have a fixed package.");
  }

  private ObservationView toView(PriceObservation observation) {
    return new ObservationView(
        observation.getId(),
        observation.getSkuId(),
        observation.getAmount(),
        observation.getBasisQuantity(),
        units.byId(observation.getBasisUnitId()).code(),
        observation.getObservedAt(),
        observation.getSource().name());
  }

  public record RecordCommand(
      UUID skuId, BigDecimal amount, BigDecimal basisQuantity, String unit, Instant observedAt) {}

  public record ObservationView(
      UUID id,
      UUID skuId,
      BigDecimal amount,
      BigDecimal basisQuantity,
      String unitCode,
      Instant observedAt,
      String source) {}
}
