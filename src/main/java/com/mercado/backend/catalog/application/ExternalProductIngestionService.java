package com.mercado.backend.catalog.application;

import com.mercado.backend.catalog.application.port.ExternalProduct;
import com.mercado.backend.catalog.application.port.LookupOutcome;
import com.mercado.backend.catalog.model.Category;
import com.mercado.backend.catalog.model.ExternalCatalogLookup;
import com.mercado.backend.catalog.model.ExternalCatalogLookupResult;
import com.mercado.backend.catalog.model.Gtin;
import com.mercado.backend.catalog.model.Product;
import com.mercado.backend.catalog.model.ProductIdentifier;
import com.mercado.backend.catalog.model.Sku;
import com.mercado.backend.catalog.repository.CategoryRepository;
import com.mercado.backend.catalog.repository.ExternalCatalogLookupRepository;
import com.mercado.backend.catalog.repository.ExternalCatalogSourceRepository;
import com.mercado.backend.catalog.repository.ProductIdentifierRepository;
import com.mercado.backend.catalog.repository.ProductRepository;
import com.mercado.backend.catalog.repository.SkuRepository;
import com.mercado.backend.measurement.application.MeasurementUnitCatalog;
import com.mercado.backend.measurement.application.Unit;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stores what an external catalog answered: the raw evidence per source and, for a found product, a
 * PROVISIONAL Product, SKU, and identifier. Used by on-demand lookups and bulk imports.
 *
 * <p>A concurrent writer for the same GTIN makes this transaction fail on a unique constraint;
 * callers retry once, and the retry takes the "already known" path.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExternalProductIngestionService {
  private final ProductRepository products;
  private final SkuRepository skus;
  private final ProductIdentifierRepository identifiers;
  private final CategoryRepository categories;
  private final ExternalCatalogSourceRepository sources;
  private final ExternalCatalogLookupRepository lookups;
  private final MeasurementUnitCatalog units;
  private final GtinSkuCache gtinSkus;
  private final Clock clock;

  /** Records every source's answer; returns the SKU created or refreshed from a found product. */
  @Transactional
  public Optional<UUID> recordOutcome(Gtin gtin, LookupOutcome outcome) {
    Instant now = Instant.now(clock);
    outcome
        .sourcesWithoutMatch()
        .forEach(
            code ->
                upsertLookup(
                    code, gtin, ExternalCatalogLookupResult.NOT_FOUND, null, null, null, now));
    outcome
        .sourcesFailed()
        .forEach(
            code ->
                upsertLookup(code, gtin, ExternalCatalogLookupResult.ERROR, null, null, null, now));
    return outcome.product().map(product -> ingest(product, now));
  }

  /** Stores one found product and its FOUND answer; returns its SKU id. */
  @Transactional
  public UUID ingest(ExternalProduct product) {
    return ingest(product, Instant.now(clock));
  }

  private UUID ingest(ExternalProduct product, Instant now) {
    if (!sources.existsById(product.sourceCode())) {
      throw new IllegalStateException("External source is not registered: " + product.sourceCode());
    }
    Gtin gtin = product.gtin();
    Optional<Unit> packageUnit =
        Optional.ofNullable(product.packageUnitCode()).flatMap(units::findByCode);
    var packageQuantity = packageUnit.isPresent() ? product.packageQuantity() : null;
    UUID packageUnitId = packageUnit.map(Unit::id).orElse(null);
    UUID categoryId = resolveCategory(product.categorySlug());
    String name = truncate(product.name().strip(), 200);
    String brand = truncate(product.brand(), 120);
    String variant = truncate(product.variant(), 160);

    UUID skuId =
        identifiers
            .findByNormalizedValueForUpdate(gtin.normalized())
            .map(
                identifier -> {
                  Sku sku = skus.findById(identifier.getSkuId()).orElseThrow();
                  if (sku.isUnverifiedProvisional()) {
                    sku.deactivate(now);
                    UUID sourceSkuId =
                        createSourceSku(
                            name,
                            brand,
                            categoryId,
                            variant,
                            packageQuantity,
                            packageUnitId,
                            product,
                            now);
                    identifier.reassignTo(sourceSkuId);
                    return sourceSkuId;
                  }
                  if (sku.acceptsUpdatesFrom(product.sourceCode())) {
                    sku.refreshFromSource(
                        variant, packageQuantity, packageUnitId, product.imageUrl(), now);
                    products
                        .findById(sku.getProductId())
                        .orElseThrow()
                        .describe(name, brand, categoryId, now);
                  }
                  return sku.getId();
                })
            .orElseGet(
                () -> {
                  UUID createdId =
                      createSourceSku(
                          name,
                          brand,
                          categoryId,
                          variant,
                          packageQuantity,
                          packageUnitId,
                          product,
                          now);
                  identifiers.saveAndFlush(ProductIdentifier.of(createdId, gtin, now));
                  return createdId;
                });

    upsertLookup(
        product.sourceCode(),
        gtin,
        ExternalCatalogLookupResult.FOUND,
        product.rawPayload(),
        product.sourceModifiedAt(),
        skuId,
        now);
    gtinSkus.forget(gtin);
    return skuId;
  }

  private UUID createSourceSku(
      String name,
      String brand,
      UUID categoryId,
      String variant,
      BigDecimal packageQuantity,
      UUID packageUnitId,
      ExternalProduct source,
      Instant now) {
    Product created = products.save(Product.create(name, brand, categoryId, now));
    return skus.save(
            Sku.fromExternalSource(
                created.getId(),
                variant,
                packageQuantity,
                packageUnitId,
                source.sourceCode(),
                source.imageUrl(),
                now))
        .getId();
  }

  private void upsertLookup(
      String sourceCode,
      Gtin gtin,
      ExternalCatalogLookupResult result,
      String payload,
      Instant sourceModifiedAt,
      UUID skuId,
      Instant now) {
    lookups
        .findBySourceCodeAndNormalizedGtin(sourceCode, gtin.normalized())
        .ifPresentOrElse(
            lookup -> lookup.update(result, payload, sourceModifiedAt, skuId, now),
            () ->
                lookups.save(
                    ExternalCatalogLookup.record(
                        sourceCode,
                        gtin.normalized(),
                        result,
                        payload,
                        sourceModifiedAt,
                        skuId,
                        now)));
    lookups.flush();
  }

  private UUID resolveCategory(String slug) {
    if (slug == null) {
      return null;
    }
    Optional<Category> category = categories.findBySlugAndActiveTrue(slug);
    if (category.isEmpty()) {
      log.warn(
          "External product mapped to unknown category slug '{}'; leaving it uncategorized", slug);
    }
    return category.map(Category::getId).orElse(null);
  }

  private static String truncate(String value, int max) {
    if (value == null || value.isBlank()) {
      return null;
    }
    String trimmed = value.strip();
    return trimmed.length() <= max ? trimmed : trimmed.substring(0, max).strip();
  }
}
