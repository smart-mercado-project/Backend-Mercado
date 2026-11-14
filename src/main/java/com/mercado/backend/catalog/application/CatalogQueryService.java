package com.mercado.backend.catalog.application;

import com.mercado.backend.catalog.model.Category;
import com.mercado.backend.catalog.model.ExternalCatalogSource;
import com.mercado.backend.catalog.model.Gtin;
import com.mercado.backend.catalog.model.Product;
import com.mercado.backend.catalog.model.Sku;
import com.mercado.backend.catalog.repository.CatalogSearchRepository;
import com.mercado.backend.catalog.repository.CategoryRepository;
import com.mercado.backend.catalog.repository.ExternalCatalogSourceRepository;
import com.mercado.backend.catalog.repository.ProductIdentifierRepository;
import com.mercado.backend.catalog.repository.ProductRepository;
import com.mercado.backend.catalog.repository.SkuRepository;
import com.mercado.backend.measurement.application.MeasurementUnitCatalog;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read side of the local catalog, shared by the catalog API, the cart, and purchase history. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CatalogQueryService {
  public static final int MAX_SEARCH_RESULTS = 50;
  private static final Duration REFERENCE_EXPIRY = Duration.ofMinutes(10);

  private final SkuRepository skus;
  private final ProductRepository products;
  private final ProductIdentifierRepository identifiers;
  private final CategoryRepository categories;
  private final ExternalCatalogSourceRepository sources;
  private final CatalogSearchRepository search;
  private final MeasurementUnitCatalog units;
  private final GtinSkuCache gtinSkus;
  private volatile Reference reference;

  public Optional<SkuView> findActiveSku(UUID skuId) {
    return skus.findByIdAndActiveTrue(skuId)
        .filter(sku -> !sku.isUnverifiedProvisional())
        .map(sku -> describeSkus(List.of(sku)).get(sku.getId()));
  }

  /** Describes categories by id, each with its full path such as "Produce > Fruits". */
  public Map<UUID, SkuView.CategoryView> describeCategories(Collection<UUID> categoryIds) {
    Map<UUID, Category> categoriesById = categoriesWithAncestors(new HashSet<>(categoryIds));
    Map<UUID, SkuView.CategoryView> views = new HashMap<>();
    for (UUID id : categoryIds) {
      SkuView.CategoryView view = categoryView(id, categoriesById);
      if (view != null) {
        views.put(id, view);
      }
    }
    return views;
  }

  /** Distinct brands of products a shopper can select, for reading brands on shelf labels. */
  public List<String> activeBrands() {
    return products.findBrandsOfSelectableProducts();
  }

  public Optional<SkuView> findActiveSkuByGtin(Gtin gtin) {
    return gtinSkus.get(
        gtin,
        () ->
            identifiers
                .findByNormalizedValue(gtin.normalized())
                .flatMap(identifier -> findActiveSku(identifier.getSkuId())));
  }

  /** Describes active, selectable SKUs by id. */
  public Map<UUID, SkuView> findActiveSkus(Collection<UUID> skuIds) {
    if (skuIds.isEmpty()) {
      return Map.of();
    }
    List<Sku> active =
        skus.findAllById(new HashSet<>(skuIds)).stream()
            .filter(Sku::isActive)
            .filter(sku -> !sku.isUnverifiedProvisional())
            .toList();
    return describeSkus(active);
  }

  /** Describes SKUs by id, including inactive ones, for snapshots and history. */
  public Map<UUID, SkuView> describe(Collection<UUID> skuIds) {
    if (skuIds.isEmpty()) {
      return Map.of();
    }
    return describeSkus(skus.findAllById(new HashSet<>(skuIds)));
  }

  public List<SkuView> search(String query, int limit) {
    List<UUID> ids = search.searchActiveSkuIds(query, Math.clamp(limit, 1, MAX_SEARCH_RESULTS));
    Map<UUID, SkuView> views = describe(ids);
    return ids.stream().map(views::get).toList();
  }

  private Map<UUID, SkuView> describeSkus(List<Sku> found) {
    Map<UUID, Product> productsById =
        products
            .findAllById(found.stream().map(Sku::getProductId).collect(Collectors.toSet()))
            .stream()
            .collect(Collectors.toMap(Product::getId, Function.identity()));
    Map<UUID, Category> categoriesById =
        categoriesWithAncestors(
            productsById.values().stream()
                .map(Product::getCategoryId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet()));
    Map<String, ExternalCatalogSource> sourcesByCode =
        reference(
                found.stream()
                    .map(Sku::getExternalSourceCode)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet()),
                Set.of())
            .sources();

    Map<UUID, SkuView> views = new LinkedHashMap<>();
    for (Sku sku : found) {
      Product product = productsById.get(sku.getProductId());
      views.put(sku.getId(), view(sku, product, categoriesById, sourcesByCode));
    }
    return views;
  }

  private SkuView view(
      Sku sku,
      Product product,
      Map<UUID, Category> categoriesById,
      Map<String, ExternalCatalogSource> sourcesByCode) {
    ExternalCatalogSource source =
        sku.getExternalSourceCode() == null ? null : sourcesByCode.get(sku.getExternalSourceCode());
    return new SkuView(
        sku.getId(),
        product.getName(),
        product.getBrand(),
        sku.getVariant(),
        sku.getPackageQuantity(),
        sku.getPackageUnitId() == null ? null : units.byId(sku.getPackageUnitId()).code(),
        sku.getSellingMode(),
        categoryView(product.getCategoryId(), categoriesById),
        sku.getImageUrl(),
        sku.getCatalogStatus(),
        source == null
            ? null
            : new SkuView.ExternalSourceView(
                source.getCode(),
                source.getDisplayName(),
                source.getLicenseName(),
                source.getLicenseUrl(),
                source.getAttributionUrl()),
        sku.getCreatedByUserId() != null);
  }

  private static SkuView.CategoryView categoryView(
      UUID categoryId, Map<UUID, Category> categoriesById) {
    Category category = categoryId == null ? null : categoriesById.get(categoryId);
    if (category == null) {
      return null;
    }
    List<String> names = new ArrayList<>();
    for (Category node = category;
        node != null;
        node = node.getParentId() == null ? null : categoriesById.get(node.getParentId())) {
      names.addFirst(node.getName());
    }
    return new SkuView.CategoryView(
        category.getId(), category.getSlug(), category.getName(), String.join(" > ", names));
  }

  /** Categories with their ancestors, from the in-memory taxonomy. */
  private Map<UUID, Category> categoriesWithAncestors(Set<UUID> ids) {
    return reference(Set.of(), ids).categories();
  }

  /**
   * The whole category taxonomy and the external catalog sources, which change only through
   * migrations and the source registration at startup. Kept in memory and reloaded after {@link
   * #REFERENCE_EXPIRY}, or at once when a code or id the caller needs is missing.
   */
  private record Reference(
      Map<UUID, Category> categories, Map<String, ExternalCatalogSource> sources, long loadedAt) {
    boolean holds(Set<String> sourceCodes, Set<UUID> categoryIds) {
      return categories.keySet().containsAll(categoryIds)
          && sources.keySet().containsAll(sourceCodes);
    }
  }

  private Reference reference(Set<String> sourceCodes, Set<UUID> categoryIds) {
    Reference current = reference;
    if (current == null
        || System.nanoTime() - current.loadedAt() > REFERENCE_EXPIRY.toNanos()
        || !current.holds(sourceCodes, categoryIds)) {
      current =
          new Reference(
              categories.findAll().stream()
                  .collect(Collectors.toUnmodifiableMap(Category::getId, Function.identity())),
              sources.findAll().stream()
                  .collect(
                      Collectors.toUnmodifiableMap(
                          ExternalCatalogSource::getCode, Function.identity())),
              System.nanoTime());
      reference = current;
    }
    return current;
  }
}
