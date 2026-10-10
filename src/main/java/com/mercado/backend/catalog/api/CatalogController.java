package com.mercado.backend.catalog.api;

import com.mercado.backend.catalog.application.CatalogLookupService;
import com.mercado.backend.catalog.application.CatalogQueryService;
import com.mercado.backend.common.api.ApiProblemDetail;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/catalog")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(
    name = "Catalog",
    description =
        "Product identity by barcode or text. Catalog data never includes a price: the shopper "
            + "always enters the shelf price.")
public class CatalogController {
  private final CatalogLookupService lookup;
  private final CatalogQueryService catalog;
  private final CatalogApiMapper mapper;

  @GetMapping("/lookup")
  @Operation(
      summary = "Look up a barcode",
      description =
          "Searches the local catalog, then the configured external catalog. Unknown codes and "
              + "external catalog failures return `found: false` so the client can continue with "
              + "manual entry.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Lookup completed (found or not found)."),
    @ApiResponse(
        responseCode = "400",
        description = "`INVALID_GTIN`: wrong length, non-digits, bad check digit, or store code.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class)))
  })
  public CatalogDtos.LookupResponse lookup(@RequestParam String barcode) {
    CatalogLookupService.CatalogLookupResult result = lookup.lookup(barcode);
    return new CatalogDtos.LookupResponse(
        result.found(), result.barcode(), mapper.toResponse(result.sku()));
  }

  @GetMapping("/skus")
  @Operation(
      summary = "Search the catalog",
      description =
          "Case- and accent-insensitive search in product name, brand, and variant; every word "
              + "must match. A numeric query matches barcodes by prefix. Only the local catalog is "
              + "searched.")
  public CatalogDtos.SearchResponse search(
      @RequestParam("q") String query, @RequestParam(defaultValue = "20") int limit) {
    return new CatalogDtos.SearchResponse(
        catalog.search(query, limit).stream().map(mapper::toResponse).toList());
  }
}
