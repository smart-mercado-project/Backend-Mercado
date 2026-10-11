package com.mercado.backend.catalog.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.UUID;

public final class CatalogDtos {
  private CatalogDtos() {}

  @Schema(
      name = "CatalogLookupResponse",
      description =
          "Barcode lookup result. `found: false` is a normal answer, also used when the external "
              + "catalog is unavailable: continue with a private manual cart line. A lookup never "
              + "returns a price.")
  public record LookupResponse(
      boolean found,
      @Schema(
              description =
                  "The GTIN (Global Trade Item Number) submitted for lookup, returned as digits "
                      + "with leading zeroes preserved.",
              example = "7891000100103")
          String barcode,
      @Schema(
              description =
                  "Found catalog presentation; send sku.id as skuId when adding it to the cart.")
          SkuResponse sku) {}

  @Schema(name = "CatalogSearchResponse")
  public record SearchResponse(List<SkuResponse> items) {}

  @Schema(
      name = "CatalogSku",
      description =
          "A SKU (Stock Keeping Unit) is one specific, selectable product presentation in the "
              + "catalog; it does not include a price.")
  public record SkuResponse(
      @Schema(
              description =
                  "ID of this catalog presentation; send it as skuId when adding this choice to a cart.")
          UUID id,
      @Schema(example = "Leite Condensado Integral Moça") String name,
      @Schema(example = "Nestlé") String brand,
      String variant,
      QuantityResponse packageContent,
      @Schema(example = "FIXED_PACKAGE") String sellingMode,
      CategoryResponse category,
      String imageUrl,
      @Schema(
              description =
                  "PROVISIONAL records from external catalogs may be incomplete. Their identity "
                      + "is read-only in catalog-linked cart lines.",
              example = "PROVISIONAL")
          String catalogStatus,
      @Schema(description = "External catalog attribution. Show it with the product data.")
          SourceResponse source,
      @Schema(
              description =
                  "Legacy provenance flag for historical shopper-created SKUs; these are not selectable.")
          boolean contributedByShoppers) {}

  @Schema(name = "Quantity")
  public record QuantityResponse(
      @Schema(example = "395") String quantity, @Schema(example = "G") String unit) {}

  @Schema(name = "CatalogCategory")
  public record CategoryResponse(
      @Schema(example = "dairy-and-deli-milk") String slug,
      @Schema(example = "Milk") String name,
      @Schema(example = "Dairy & Deli > Milk") String path) {}

  @Schema(name = "ExternalCatalogSource")
  public record SourceResponse(
      @Schema(example = "open-food-facts") String code,
      @Schema(example = "Open Food Facts") String displayName,
      @Schema(example = "ODbL 1.0") String licenseName,
      String licenseUrl,
      String attributionUrl) {}
}
