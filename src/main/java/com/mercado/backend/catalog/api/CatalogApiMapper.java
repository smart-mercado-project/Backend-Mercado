package com.mercado.backend.catalog.api;

import com.mercado.backend.catalog.application.SkuView;
import com.mercado.backend.common.api.Decimals;
import org.springframework.stereotype.Component;

@Component
public class CatalogApiMapper {
  public CatalogDtos.SkuResponse toResponse(SkuView sku) {
    if (sku == null) {
      return null;
    }
    return new CatalogDtos.SkuResponse(
        sku.id(),
        sku.name(),
        sku.brand(),
        sku.variant(),
        sku.packageQuantity() == null
            ? null
            : new CatalogDtos.QuantityResponse(
                Decimals.quantity(sku.packageQuantity()), sku.packageUnitCode()),
        sku.sellingMode().name(),
        sku.category() == null
            ? null
            : new CatalogDtos.CategoryResponse(
                sku.category().slug(), sku.category().name(), sku.category().path()),
        sku.imageUrl(),
        sku.catalogStatus().name(),
        toResponse(sku.source()),
        sku.contributedByShopper());
  }

  public CatalogDtos.SourceResponse toResponse(SkuView.ExternalSourceView source) {
    return source == null
        ? null
        : new CatalogDtos.SourceResponse(
            source.code(),
            source.displayName(),
            source.licenseName(),
            source.licenseUrl(),
            source.attributionUrl());
  }
}
