package com.mercado.backend.pricing.api;

import com.mercado.backend.common.api.ApiProblemDetail;
import com.mercado.backend.pricing.application.ProductComparisonService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(
    name = "Comparisons",
    description =
        "Compare any number of comparable products on a common unit-price basis using the "
            + "shopper's private price observations. Read-only with respect to the active cart.")
public class ProductComparisonController {
  private final ProductComparisonService comparisons;
  private final ComparisonApiMapper mapper;

  @PostMapping("/api/comparisons")
  @Operation(
      summary = "Compare products by normalized unit price",
      description =
          "Accepts N products (with no 3-product limit), normalizes comparable products to the "
              + "same supported unit (KG, L, UNIT, M or WASH), and returns each product's observed price, "
              + "observation date, normalized unit price, and difference or savings against the "
              + "selected reference. Missing observations and incompatible units are reported "
              + "explicitly per product. Never modifies the active shopping session or cart.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Comparison completed."),
    @ApiResponse(
        responseCode = "400",
        description =
            "`VALIDATION_FAILED`, `INVALID_COMPARISON`, `INVALID_COMPARISON_REFERENCE`, "
                + "`COMPARISON_UNIT_MISMATCH`, or `UNKNOWN_UNIT`.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class))),
    @ApiResponse(
        responseCode = "404",
        description = "`SKU_NOT_FOUND` or `COMPARISON_GROUP_NOT_FOUND`.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class)))
  })
  public ComparisonDtos.ComparisonResponse compare(
      @AuthenticationPrincipal Jwt jwt,
      @Valid @RequestBody ComparisonDtos.CompareProductsRequest request) {
    return mapper.toResponse(
        comparisons.compare(UUID.fromString(jwt.getSubject()), mapper.toCommand(request)));
  }

  @GetMapping("/api/comparisons")
  @Operation(
      summary = "Compare products by query parameters",
      description =
          "Read-only GET alternative for comparing N products by normalized unit price. "
              + "Supply `skuIds` as a comma-separated list or repeated query parameters.")
  public ComparisonDtos.ComparisonResponse compareByQuery(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam List<UUID> skuIds,
      @RequestParam(required = false) UUID referenceSkuId,
      @RequestParam(required = false) UUID comparisonGroupId,
      @RequestParam(required = false) String comparisonUnit) {
    return mapper.toResponse(
        comparisons.compare(
            UUID.fromString(jwt.getSubject()),
            new ProductComparisonService.CompareCommand(
                skuIds, referenceSkuId, comparisonGroupId, comparisonUnit)));
  }

  @GetMapping("/api/comparison-groups")
  @Operation(
      summary = "List active comparison groups",
      description =
          "Returns the active comparison groups (such as Price per kilogram and Price per litre) "
              + "and their denominator unit codes.")
  public ComparisonDtos.ComparisonGroupListResponse groups() {
    return new ComparisonDtos.ComparisonGroupListResponse(
        comparisons.listGroups().stream().map(mapper::toResponse).toList());
  }
}
