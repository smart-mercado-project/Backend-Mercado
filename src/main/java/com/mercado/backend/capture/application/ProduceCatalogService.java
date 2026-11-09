package com.mercado.backend.capture.application;

import com.mercado.backend.capture.model.ProduceItem;
import com.mercado.backend.capture.repository.ProduceItemRepository;
import com.mercado.backend.catalog.application.CatalogQueryService;
import com.mercado.backend.catalog.application.SkuView;
import com.mercado.backend.measurement.application.MeasurementUnitCatalog;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read side of the produce reference list, shared by the capture API, the cart and history. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProduceCatalogService {
  private final ProduceItemRepository items;
  private final CatalogQueryService catalog;
  private final MeasurementUnitCatalog units;

  /** Active items in display order: each species followed by its varieties. */
  public List<ProduceItemView> list() {
    List<ProduceItem> active = items.findByActiveTrueOrderBySortOrderAscNameAsc();
    Map<UUID, SkuView.CategoryView> categories =
        catalog.describeCategories(active.stream().map(ProduceItem::getCategoryId).toList());
    return active.stream().map(item -> view(item, categories)).toList();
  }

  public Optional<ProduceItemView> findActive(String slug) {
    return items.findBySlugAndActiveTrue(slug).map(this::view);
  }

  /** Describes items by id, active or not, for cart lines and purchase history. */
  public Map<UUID, ProduceItemView> describe(List<UUID> ids) {
    List<ProduceItem> found = items.findAllById(ids);
    Map<UUID, SkuView.CategoryView> categories =
        catalog.describeCategories(found.stream().map(ProduceItem::getCategoryId).toList());
    return found.stream()
        .collect(Collectors.toMap(ProduceItem::getId, item -> view(item, categories)));
  }

  private ProduceItemView view(ProduceItem item) {
    return view(item, catalog.describeCategories(List.of(item.getCategoryId())));
  }

  private ProduceItemView view(ProduceItem item, Map<UUID, SkuView.CategoryView> categories) {
    return new ProduceItemView(
        item.getId(),
        item.getSlug(),
        item.getName(),
        item.getSpecies(),
        List.copyOf(item.getAliases()),
        categories.get(item.getCategoryId()),
        units.byId(item.getDefaultUnitId()).code());
  }
}
