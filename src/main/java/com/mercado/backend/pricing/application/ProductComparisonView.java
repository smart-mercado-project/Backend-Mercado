package com.mercado.backend.pricing.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Read-only result of comparing N products on a normalized unit-price basis. */
public record ProductComparisonView(
    UUID comparisonGroupId,
    String comparisonGroupName,
    String comparisonUnitCode,
    UUID referenceSkuId,
    NormalizedPriceView referenceNormalizedPrice,
    List<ItemView> items) {

  public enum ComparisonStatus {
    COMPARABLE,
    MISSING_OBSERVATION,
    INCOMPATIBLE_UNIT
  }

  public record ItemView(
      UUID skuId,
      String name,
      String brand,
      String variant,
      BigDecimal packageQuantity,
      String packageUnitCode,
      boolean reference,
      ComparisonStatus status,
      String message,
      ObservedPriceView observedPrice,
      NormalizedPriceView normalizedPrice,
      BigDecimal differenceAmount,
      BigDecimal savingsAmount) {}

  public record ObservedPriceView(
      BigDecimal amount, BigDecimal basisQuantity, String unitCode, Instant observedAt) {}

  public record NormalizedPriceView(BigDecimal amount, String unitCode) {}

  public record ComparisonGroupView(UUID id, String name, String unitCode) {}
}
