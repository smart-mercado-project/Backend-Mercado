package com.mercado.backend.pricing.application;

import com.mercado.backend.catalog.application.CatalogQueryService;
import com.mercado.backend.catalog.application.SkuNotFoundException;
import com.mercado.backend.catalog.application.SkuView;
import com.mercado.backend.catalog.model.ComparisonGroup;
import com.mercado.backend.catalog.model.SkuComparisonMeasure;
import com.mercado.backend.catalog.repository.ComparisonGroupRepository;
import com.mercado.backend.catalog.repository.SkuComparisonMeasureRepository;
import com.mercado.backend.common.application.InvalidOperationException;
import com.mercado.backend.common.application.ResourceNotFoundException;
import com.mercado.backend.measurement.application.ComparisonBasis;
import com.mercado.backend.measurement.application.MeasurementUnitCatalog;
import com.mercado.backend.measurement.application.Unit;
import com.mercado.backend.measurement.application.UnitConverter;
import com.mercado.backend.pricing.application.ProductComparisonView.ComparisonGroupView;
import com.mercado.backend.pricing.application.ProductComparisonView.ComparisonStatus;
import com.mercado.backend.pricing.application.ProductComparisonView.ItemView;
import com.mercado.backend.pricing.application.ProductComparisonView.NormalizedPriceView;
import com.mercado.backend.pricing.application.ProductComparisonView.ObservedPriceView;
import com.mercado.backend.pricing.model.PriceObservation;
import com.mercado.backend.pricing.repository.PriceObservationRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Compares any number of catalog products using the shopper's private price observations normalized
 * to a common unit. Read-only: never modifies the active shopping session or cart.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProductComparisonService {
  private static final String PACKAGE = "PACKAGE";
  private static final String UNIT = "UNIT";
  private static final int CURRENCY_SCALE = 2;

  private final CatalogQueryService catalog;
  private final ComparisonGroupRepository comparisonGroups;
  private final SkuComparisonMeasureRepository comparisonMeasures;
  private final PriceObservationRepository priceObservations;
  private final MeasurementUnitCatalog units;

  public List<ComparisonGroupView> listGroups() {
    return comparisonGroups.findByActiveTrueOrderByNameAsc().stream()
        .map(
            group ->
                new ComparisonGroupView(
                    group.getId(), group.getName(), units.byId(group.getComparisonUnitId()).code()))
        .toList();
  }

  public ProductComparisonView compare(UUID userId, CompareCommand command) {
    Objects.requireNonNull(userId, "userId is required");
    validateCommand(command);

    Set<UUID> distinctSkuIds = new LinkedHashSet<>(command.skuIds());
    Map<UUID, SkuView> activeSkus = catalog.findActiveSkus(distinctSkuIds);
    for (UUID skuId : distinctSkuIds) {
      if (!activeSkus.containsKey(skuId)) {
        throw new SkuNotFoundException();
      }
    }

    Map<UUID, PriceObservation> latestObservations =
        latestObservationsBySku(userId, distinctSkuIds);
    List<SkuComparisonMeasure> allMeasures = comparisonMeasures.findBySkuIdIn(distinctSkuIds);

    TargetBasis basis = resolveTargetBasis(command, activeSkus, latestObservations, allMeasures);

    List<EvaluatedItem> evaluated = new ArrayList<>(command.skuIds().size());
    for (UUID skuId : command.skuIds()) {
      SkuView sku = activeSkus.get(skuId);
      PriceObservation observation = latestObservations.get(skuId);
      SkuComparisonMeasure measure = findMeasureForBasis(skuId, basis, allMeasures);
      evaluated.add(evaluateItem(sku, observation, measure, basis));
    }

    UUID effectiveReferenceSkuId = selectReferenceSkuId(command, evaluated);
    NormalizedPriceView referenceNormalizedPrice =
        evaluated.stream()
            .filter(item -> item.sku().id().equals(effectiveReferenceSkuId))
            .map(EvaluatedItem::normalizedPrice)
            .filter(Objects::nonNull)
            .findFirst()
            .orElse(null);

    List<ItemView> items = new ArrayList<>(evaluated.size());
    for (EvaluatedItem item : evaluated) {
      boolean isReference = item.sku().id().equals(effectiveReferenceSkuId);
      BigDecimal differenceAmount = null;
      BigDecimal savingsAmount = null;
      if (item.status() == ComparisonStatus.COMPARABLE
          && item.normalizedPrice() != null
          && referenceNormalizedPrice != null) {
        BigDecimal itemAmount = item.normalizedPrice().amount();
        BigDecimal refAmount = referenceNormalizedPrice.amount();
        differenceAmount =
            itemAmount.subtract(refAmount).setScale(CURRENCY_SCALE, RoundingMode.HALF_UP);
        savingsAmount =
            refAmount
                .subtract(itemAmount)
                .max(BigDecimal.ZERO)
                .setScale(CURRENCY_SCALE, RoundingMode.HALF_UP);
      }
      items.add(
          new ItemView(
              item.sku().id(),
              item.sku().name(),
              item.sku().brand(),
              item.sku().variant(),
              item.sku().packageQuantity(),
              item.sku().packageUnitCode(),
              isReference,
              item.status(),
              item.message(),
              item.observedPrice(),
              item.normalizedPrice(),
              differenceAmount,
              savingsAmount));
    }

    return new ProductComparisonView(
        basis.group() == null ? null : basis.group().getId(),
        basis.group() == null ? null : basis.group().getName(),
        basis.unit() == null ? null : basis.unit().code(),
        effectiveReferenceSkuId,
        referenceNormalizedPrice,
        items);
  }

  private void validateCommand(CompareCommand command) {
    if (command == null || command.skuIds() == null || command.skuIds().isEmpty()) {
      throw new InvalidOperationException(
          "INVALID_COMPARISON",
          "Invalid comparison",
          "At least one product SKU is required for comparison.");
    }
    if (command.skuIds().stream().anyMatch(Objects::isNull)) {
      throw new InvalidOperationException(
          "INVALID_COMPARISON", "Invalid comparison", "Product SKU identifiers cannot be null.");
    }
    if (command.referenceSkuId() != null && !command.skuIds().contains(command.referenceSkuId())) {
      throw new InvalidOperationException(
          "INVALID_COMPARISON_REFERENCE",
          "Invalid comparison reference",
          "The reference product must be one of the compared products.");
    }
  }

  private Map<UUID, PriceObservation> latestObservationsBySku(
      UUID userId, Set<UUID> distinctSkuIds) {
    Map<UUID, PriceObservation> latest = new LinkedHashMap<>();
    for (PriceObservation observation :
        priceObservations.findByCreatedByUserIdAndSkuIdInOrderByObservedAtDescCreatedAtDesc(
            userId, distinctSkuIds)) {
      latest.putIfAbsent(observation.getSkuId(), observation);
    }
    return latest;
  }

  private TargetBasis resolveTargetBasis(
      CompareCommand command,
      Map<UUID, SkuView> activeSkus,
      Map<UUID, PriceObservation> latestObservations,
      List<SkuComparisonMeasure> allMeasures) {
    if (command.comparisonGroupId() != null) {
      ComparisonGroup group =
          comparisonGroups
              .findByIdAndActiveTrue(command.comparisonGroupId())
              .orElseThrow(
                  () ->
                      new ResourceNotFoundException(
                          "COMPARISON_GROUP_NOT_FOUND",
                          "Comparison group not found",
                          "No active comparison group has this identifier."));
      Unit groupUnit = units.byId(group.getComparisonUnitId());
      if (command.comparisonUnit() != null && !command.comparisonUnit().isBlank()) {
        Unit requestedUnit = units.require(command.comparisonUnit());
        if (!requestedUnit.id().equals(groupUnit.id())) {
          throw new InvalidOperationException(
              "COMPARISON_UNIT_MISMATCH",
              "Comparison unit mismatch",
              "The requested comparison unit does not match the comparison group unit.");
        }
      }
      return new TargetBasis(group, groupUnit);
    }

    if (command.comparisonUnit() != null && !command.comparisonUnit().isBlank()) {
      Unit requestedUnit = units.require(command.comparisonUnit());
      ComparisonGroup group =
          comparisonGroups
              .findFirstByComparisonUnitIdAndActiveTrueOrderByCreatedAtAsc(requestedUnit.id())
              .orElse(null);
      return new TargetBasis(group, requestedUnit);
    }

    List<UUID> candidateOrder = new ArrayList<>();
    if (command.referenceSkuId() != null) {
      candidateOrder.add(command.referenceSkuId());
    }
    for (UUID skuId : command.skuIds()) {
      if (!candidateOrder.contains(skuId)) {
        candidateOrder.add(skuId);
      }
    }

    // Prefer a candidate that has an observation (starting with the reference SKU if specified).
    for (UUID skuId : candidateOrder) {
      if (latestObservations.containsKey(skuId)) {
        Optional<TargetBasis> inferred =
            inferBasisForSku(activeSkus.get(skuId), latestObservations.get(skuId), allMeasures);
        if (inferred.isPresent()) {
          return inferred.get();
        }
      }
    }

    // Fallback: infer from any SKU's declared package contents or comparison measure.
    for (UUID skuId : candidateOrder) {
      Optional<TargetBasis> inferred =
          inferBasisForSku(activeSkus.get(skuId), latestObservations.get(skuId), allMeasures);
      if (inferred.isPresent()) {
        return inferred.get();
      }
    }

    return new TargetBasis(null, null);
  }

  /**
   * The same order as the cart's comparable price: a price per mass or volume first, then the
   * package contents, then a price per unit, metre or wash.
   */
  private Optional<TargetBasis> inferBasisForSku(
      SkuView sku, PriceObservation observation, List<SkuComparisonMeasure> allMeasures) {
    Unit basisUnit = observation == null ? null : units.byId(observation.getBasisUnitId());
    if (basisUnit != null && ComparisonBasis.isContinuous(basisUnit)) {
      return ComparisonBasis.targetFor(basisUnit, units).map(this::basisForUnit);
    }
    if (sku.packageUnitCode() != null) {
      Optional<Unit> target =
          ComparisonBasis.targetFor(units.require(sku.packageUnitCode()), units);
      if (target.isPresent()) {
        return Optional.of(basisForUnit(target.get()));
      }
    }
    if (basisUnit != null) {
      Optional<Unit> target = ComparisonBasis.targetFor(basisUnit, units);
      if (target.isPresent()) {
        return Optional.of(basisForUnit(target.get()));
      }
    }
    for (SkuComparisonMeasure measure : allMeasures) {
      if (measure.getSkuId().equals(sku.id())) {
        Optional<ComparisonGroup> group =
            comparisonGroups.findByIdAndActiveTrue(measure.getComparisonGroupId());
        if (group.isPresent()) {
          return Optional.of(
              new TargetBasis(group.get(), units.byId(group.get().getComparisonUnitId())));
        }
        return Optional.of(basisForUnit(units.byId(measure.getComparisonUnitId())));
      }
    }
    return Optional.empty();
  }

  private TargetBasis basisForUnit(Unit unit) {
    ComparisonGroup group =
        comparisonGroups
            .findFirstByComparisonUnitIdAndActiveTrueOrderByCreatedAtAsc(unit.id())
            .orElse(null);
    return new TargetBasis(group, unit);
  }

  private SkuComparisonMeasure findMeasureForBasis(
      UUID skuId, TargetBasis basis, List<SkuComparisonMeasure> allMeasures) {
    if (basis.unit() == null) {
      return null;
    }
    if (basis.group() != null) {
      for (SkuComparisonMeasure measure : allMeasures) {
        if (measure.getSkuId().equals(skuId)
            && measure.getComparisonGroupId().equals(basis.group().getId())) {
          return measure;
        }
      }
    }
    for (SkuComparisonMeasure measure : allMeasures) {
      if (measure.getSkuId().equals(skuId)
          && measure.getComparisonUnitId().equals(basis.unit().id())) {
        return measure;
      }
    }
    return null;
  }

  private EvaluatedItem evaluateItem(
      SkuView sku, PriceObservation observation, SkuComparisonMeasure measure, TargetBasis basis) {
    ObservedPriceView observedPrice =
        observation == null
            ? null
            : new ObservedPriceView(
                observation.getAmount(),
                observation.getBasisQuantity(),
                units.byId(observation.getBasisUnitId()).code(),
                observation.getObservedAt());

    Unit targetUnit = basis.unit();
    if (targetUnit == null) {
      if (observation == null) {
        return new EvaluatedItem(
            sku,
            ComparisonStatus.MISSING_OBSERVATION,
            "No price observation recorded for this product.",
            null,
            null);
      }
      return new EvaluatedItem(
          sku,
          ComparisonStatus.INCOMPATIBLE_UNIT,
          "Product unit cannot be normalized to a supported comparison unit.",
          observedPrice,
          null);
    }

    if (observation == null) {
      if (!isSkuPotentiallyCompatibleWithTarget(sku, measure, targetUnit)) {
        return new EvaluatedItem(
            sku,
            ComparisonStatus.INCOMPATIBLE_UNIT,
            "Product unit is incompatible with comparison unit " + targetUnit.code() + ".",
            null,
            null);
      }
      return new EvaluatedItem(
          sku,
          ComparisonStatus.MISSING_OBSERVATION,
          "No price observation recorded for this product.",
          null,
          null);
    }

    Optional<BigDecimal> normalizedAmount =
        normalizeObservation(sku, observation, measure, targetUnit);
    if (normalizedAmount.isEmpty()) {
      return new EvaluatedItem(
          sku,
          ComparisonStatus.INCOMPATIBLE_UNIT,
          "Product unit cannot be normalized to comparison unit " + targetUnit.code() + ".",
          observedPrice,
          null);
    }

    return new EvaluatedItem(
        sku,
        ComparisonStatus.COMPARABLE,
        null,
        observedPrice,
        new NormalizedPriceView(normalizedAmount.get(), targetUnit.code()));
  }

  private boolean isSkuPotentiallyCompatibleWithTarget(
      SkuView sku, SkuComparisonMeasure measure, Unit targetUnit) {
    if (measure != null && measure.getComparisonUnitId().equals(targetUnit.id())) {
      return true;
    }
    if (ComparisonBasis.targetFor(targetUnit, units).isEmpty()) {
      return false;
    }
    if (sku.packageUnitCode() != null) {
      Unit pkgUnit = units.require(sku.packageUnitCode());
      return pkgUnit.sameDimensionAs(targetUnit);
    }
    return true;
  }

  private Optional<BigDecimal> normalizeObservation(
      SkuView sku, PriceObservation observation, SkuComparisonMeasure measure, Unit targetUnit) {
    Unit basisUnit = units.byId(observation.getBasisUnitId());

    if (measure != null && measure.getComparisonUnitId().equals(targetUnit.id())) {
      Unit referenceUnit = units.byId(measure.getReferenceUnitId());
      Optional<BigDecimal> convertedBasis =
          convertObservationBasis(sku, observation.getBasisQuantity(), basisUnit, referenceUnit);
      if (convertedBasis.isPresent() && convertedBasis.get().signum() > 0) {
        BigDecimal denominator = convertedBasis.get().multiply(measure.getComparisonQuantity());
        if (denominator.signum() > 0) {
          return Optional.of(
              observation
                  .getAmount()
                  .multiply(measure.getReferenceQuantity())
                  .divide(denominator, CURRENCY_SCALE, RoundingMode.HALF_UP));
        }
      }
    }

    if (ComparisonBasis.targetFor(targetUnit, units).isEmpty()) {
      return Optional.empty();
    }

    Optional<BigDecimal> quantityInTarget =
        convertObservationBasis(sku, observation.getBasisQuantity(), basisUnit, targetUnit);
    if (quantityInTarget.isEmpty() || quantityInTarget.get().signum() <= 0) {
      return Optional.empty();
    }
    return Optional.of(
        observation
            .getAmount()
            .divide(quantityInTarget.get(), CURRENCY_SCALE, RoundingMode.HALF_UP));
  }

  private Optional<BigDecimal> convertObservationBasis(
      SkuView sku, BigDecimal basisQuantity, Unit basisUnit, Unit targetUnit) {
    if (basisQuantity == null || basisQuantity.signum() <= 0) {
      return Optional.empty();
    }
    // A price per package or per item is spread over what each holds, before a count price is
    // taken as the rate: 12 eggs at R$ 14,40 the pack are R$ 1,20 each, not R$ 14,40.
    if (isPackageOrUnit(basisUnit)
        && sku.packageQuantity() != null
        && sku.packageUnitCode() != null) {
      Unit pkgUnit = units.require(sku.packageUnitCode());
      if (pkgUnit.sameDimensionAs(targetUnit)) {
        BigDecimal singlePackageInTarget =
            UnitConverter.convert(sku.packageQuantity(), pkgUnit, targetUnit);
        return Optional.of(basisQuantity.multiply(singlePackageInTarget));
      }
    }
    if (basisUnit.sameDimensionAs(targetUnit)) {
      return Optional.of(UnitConverter.convert(basisQuantity, basisUnit, targetUnit));
    }
    return Optional.empty();
  }

  private static UUID selectReferenceSkuId(CompareCommand command, List<EvaluatedItem> evaluated) {
    if (command.referenceSkuId() != null) {
      return command.referenceSkuId();
    }
    return evaluated.stream()
        .filter(item -> item.status() == ComparisonStatus.COMPARABLE)
        .map(item -> item.sku().id())
        .findFirst()
        .orElseGet(() -> command.skuIds().getFirst());
  }

  private static boolean isPackageOrUnit(Unit unit) {
    return PACKAGE.equals(unit.code()) || UNIT.equals(unit.code());
  }

  public record CompareCommand(
      List<UUID> skuIds, UUID referenceSkuId, UUID comparisonGroupId, String comparisonUnit) {}

  private record TargetBasis(ComparisonGroup group, Unit unit) {}

  private record EvaluatedItem(
      SkuView sku,
      ComparisonStatus status,
      String message,
      ObservedPriceView observedPrice,
      NormalizedPriceView normalizedPrice) {}
}
