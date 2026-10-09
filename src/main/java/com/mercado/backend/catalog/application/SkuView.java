package com.mercado.backend.catalog.application;

import com.mercado.backend.catalog.model.CatalogStatus;
import com.mercado.backend.catalog.model.SellingMode;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * A sellable presentation with its product data, ready for snapshots and responses.
 *
 * @param source external catalog attribution; null for shopper-created SKUs
 * @param contributedByShopper true when a shopper created the SKU for an unknown code
 */
public record SkuView(
    UUID id,
    String name,
    String brand,
    String variant,
    BigDecimal packageQuantity,
    String packageUnitCode,
    SellingMode sellingMode,
    CategoryView category,
    String imageUrl,
    CatalogStatus catalogStatus,
    ExternalSourceView source,
    boolean contributedByShopper) {

  public record CategoryView(UUID id, String slug, String name, String path) {}

  public record ExternalSourceView(
      String code,
      String displayName,
      String licenseName,
      String licenseUrl,
      String attributionUrl) {}
}
