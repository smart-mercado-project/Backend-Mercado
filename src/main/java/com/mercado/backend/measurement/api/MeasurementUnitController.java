package com.mercado.backend.measurement.api;

import com.mercado.backend.measurement.application.MeasurementUnitCatalog;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/measurement-units")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(
    name = "Reference data",
    description = "Measurement units used by quantities, package contents, and price bases.")
public class MeasurementUnitController {
  private final MeasurementUnitCatalog units;

  @GetMapping
  @Operation(
      summary = "List measurement units",
      description =
          "Returns the active units. Requests and responses identify a unit by its `code`. Units "
              + "convert only within the same `dimension`; PACKAGE does not convert to UNIT.")
  public UnitListResponse list() {
    return new UnitListResponse(
        units.active().stream()
            .map(unit -> new UnitResponse(unit.code(), unit.symbol(), unit.dimension()))
            .toList());
  }

  @Schema(name = "MeasurementUnitList")
  public record UnitListResponse(List<UnitResponse> items) {}

  @Schema(name = "MeasurementUnit")
  public record UnitResponse(
      @Schema(example = "KG") String code,
      @Schema(example = "kg") String symbol,
      @Schema(example = "MASS") String dimension) {}
}
