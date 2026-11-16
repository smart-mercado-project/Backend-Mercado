package com.mercado.backend.pricing.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class ComparisonDtos {
  private ComparisonDtos() {}

  @Schema(
      name = "CompareProductsRequest",
      description =
          "Compares any number of catalog products (N >= 1, with no 3-product limit) using the "
              + "shopper's latest private price observations normalized to a common unit.")
  public record CompareProductsRequest(
      @Schema(
              description = "Ordered list of catalog SKU IDs to compare (no upper limit).",
              example =
                  "[\"30000000-0000-0000-0000-000000000010\", \"30000000-0000-0000-0000-000000000011\"]")
          @NotEmpty
          List<@NotNull UUID> skuIds,
      @Schema(
              description =
                  "Optional SKU ID among skuIds to use as the reference for difference and savings. "
                      + "Defaults to the first comparable product in skuIds.")
          UUID referenceSkuId,
      @Schema(
              description =
                  "Optional comparison group ID (e.g., Price per kilogram or Price per litre).")
          UUID comparisonGroupId,
      @Schema(
              description =
                  "Optional target unit code (KG, L, UNIT, M or WASH). Inferred from the reference product when omitted.",
              example = "KG")
          @Size(max = 32)
          String comparisonUnit) {}

  @Schema(
      name = "ProductComparisonResponse",
      description =
          "Normalized unit-price comparison across N products. Does not modify the active shopping session or cart.")
  public record ComparisonResponse(
      UUID comparisonGroupId,
      @Schema(example = "Price per kilogram") String comparisonGroupName,
      @Schema(example = "KG") String comparisonUnit,
      UUID referenceSkuId,
      NormalizedPriceResponse referenceNormalizedPrice,
      List<ComparisonItemResponse> items) {}

  @Schema(name = "ProductComparisonItem")
  public record ComparisonItemResponse(
      UUID skuId,
      @Schema(example = "Café Torrado e Moído") String name,
      @Schema(example = "Pilão") String brand,
      String variant,
      QuantityResponse packageContent,
      @Schema(description = "True when this product is the selected reference for the comparison.")
          boolean reference,
      @Schema(
              description = "COMPARABLE, MISSING_OBSERVATION, or INCOMPATIBLE_UNIT.",
              example = "COMPARABLE")
          String status,
      @Schema(description = "Explanation when status is MISSING_OBSERVATION or INCOMPATIBLE_UNIT.")
          String message,
      ObservedPriceResponse observedPrice,
      NormalizedPriceResponse normalizedPrice,
      @Schema(
              description =
                  "Signed normalized unit-price difference against the reference (item minus reference).",
              example = "-2.80")
          String differenceAmount,
      @Schema(
              description =
                  "Non-negative normalized unit-price savings against the reference (zero when equal or more expensive).",
              example = "2.80")
          String savingsAmount) {}

  @Schema(name = "ComparisonQuantity")
  public record QuantityResponse(
      @Schema(example = "500") String quantity, @Schema(example = "G") String unit) {}

  @Schema(name = "ObservedPrice")
  public record ObservedPriceResponse(
      @Schema(example = "13.90") String amount,
      @Schema(example = "1") String basisQuantity,
      @Schema(example = "PACKAGE") String unit,
      Instant observedAt) {}

  @Schema(name = "NormalizedPrice")
  public record NormalizedPriceResponse(
      @Schema(example = "27.80") String amount, @Schema(example = "KG") String unit) {}

  @Schema(name = "ComparisonGroup")
  public record ComparisonGroupResponse(
      UUID id,
      @Schema(example = "Price per kilogram") String name,
      @Schema(example = "KG") String unit) {}

  @Schema(name = "ComparisonGroupList")
  public record ComparisonGroupListResponse(List<ComparisonGroupResponse> items) {}

  @Schema(
      name = "RecordPriceObservationRequest",
      description =
          "Records a private price observation for a catalog SKU without adding it to a cart.")
  public record RecordPriceObservationRequest(
      @NotNull UUID skuId,
      @Schema(type = "string", example = "13.90")
          @NotNull
          @DecimalMin("0.00")
          @Digits(integer = 12, fraction = 2)
          BigDecimal amount,
      @Schema(
              type = "string",
              example = "1",
              description = "Quantity to which the price applies; defaults to 1.")
          @DecimalMin(value = "0", inclusive = false)
          @Digits(integer = 12, fraction = 6)
          BigDecimal basisQuantity,
      @Schema(
              example = "PACKAGE",
              description = "Unit for the price basis; defaults to PACKAGE for fixed-package SKUs.")
          @Size(max = 32)
          String unit,
      Instant observedAt) {}

  @Schema(
      name = "RecordPriceObservationBatchRequest",
      description =
          "Several private price observations at once, such as the prices seen while comparing"
              + " products on a shelf. All are recorded, or none.")
  public record RecordPriceObservationBatchRequest(
      @NotEmpty @Size(max = RECORD_BATCH_LIMIT) List<@Valid RecordPriceObservationRequest> items) {}

  /** How many observations one batch may carry: a shelf comparison, not a price list. */
  public static final int RECORD_BATCH_LIMIT = 20;

  @Schema(name = "PriceObservation")
  public record PriceObservationResponse(
      UUID id,
      UUID skuId,
      @Schema(example = "13.90") String amount,
      @Schema(example = "1") String basisQuantity,
      @Schema(example = "PACKAGE") String unit,
      Instant observedAt,
      @Schema(example = "USER_INPUT") String source) {}

  @Schema(name = "PriceObservationList")
  public record PriceObservationListResponse(List<PriceObservationResponse> items) {}
}
