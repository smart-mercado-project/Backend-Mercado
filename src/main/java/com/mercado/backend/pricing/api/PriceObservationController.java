package com.mercado.backend.pricing.api;

import com.mercado.backend.common.api.ApiProblemDetail;
import com.mercado.backend.pricing.application.PriceObservationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/price-observations")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(
    name = "Comparisons",
    description =
        "Compare any number of comparable products on a common unit-price basis using the "
            + "shopper's private price observations. Read-only with respect to the active cart.")
public class PriceObservationController {
  private final PriceObservationService observations;
  private final ComparisonApiMapper mapper;

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(
      summary = "Record a private price observation",
      description =
          "Records a dated shelf-price observation for a catalog SKU, private to the authenticated "
              + "user, without modifying the active shopping session or cart.")
  public ComparisonDtos.PriceObservationResponse record(
      @AuthenticationPrincipal Jwt jwt,
      @Valid @RequestBody ComparisonDtos.RecordPriceObservationRequest request) {
    return mapper.toResponse(
        observations.record(UUID.fromString(jwt.getSubject()), mapper.toCommand(request)));
  }

  @PostMapping("/batch")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(
      summary = "Record several private price observations",
      description =
          "Records up to "
              + ComparisonDtos.RECORD_BATCH_LIMIT
              + " dated shelf-price observations at once, such as the prices seen while comparing"
              + " products, private to the authenticated user. All are recorded, or none: an"
              + " unknown SKU answers 404 and records nothing.")
  @ApiResponses({
    @ApiResponse(responseCode = "201", description = "All observations recorded."),
    @ApiResponse(
        responseCode = "400",
        description = "Empty, too many, or an invalid observation.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class))),
    @ApiResponse(
        responseCode = "404",
        description = "An observation names an unknown SKU; none was recorded.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class)))
  })
  public ComparisonDtos.PriceObservationListResponse recordAll(
      @AuthenticationPrincipal Jwt jwt,
      @Valid @RequestBody ComparisonDtos.RecordPriceObservationBatchRequest request) {
    return new ComparisonDtos.PriceObservationListResponse(
        observations
            .recordAll(
                UUID.fromString(jwt.getSubject()),
                request.items().stream().map(mapper::toCommand).toList())
            .stream()
            .map(mapper::toResponse)
            .toList());
  }

  @GetMapping
  @Operation(
      summary = "List private price observations",
      description =
          "Returns the authenticated user's price observations ordered from most recent to oldest.")
  public ComparisonDtos.PriceObservationListResponse list(
      @AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) UUID skuId) {
    return new ComparisonDtos.PriceObservationListResponse(
        observations.list(UUID.fromString(jwt.getSubject()), skuId).stream()
            .map(mapper::toResponse)
            .toList());
  }
}
