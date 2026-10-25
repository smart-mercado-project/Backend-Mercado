package com.mercado.backend.planning.application;

import com.mercado.backend.catalog.application.CatalogQueryService;
import com.mercado.backend.catalog.application.SkuNotFoundException;
import com.mercado.backend.catalog.application.SkuView;
import com.mercado.backend.common.application.InvalidOperationException;
import com.mercado.backend.common.application.ResourceNotFoundException;
import com.mercado.backend.measurement.application.MeasurementUnitCatalog;
import com.mercado.backend.planning.model.ShoppingList;
import com.mercado.backend.planning.model.ShoppingListItem;
import com.mercado.backend.planning.repository.ShoppingListItemRepository;
import com.mercado.backend.planning.repository.ShoppingListRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ShoppingListService {
  private final ShoppingListRepository lists;
  private final ShoppingListItemRepository items;
  private final CatalogQueryService catalog;
  private final MeasurementUnitCatalog units;
  private final Clock clock;

  public record ItemInput(
      UUID skuId,
      String name,
      String brand,
      String variant,
      java.math.BigDecimal plannedQuantity,
      String plannedUnit) {}

  @Transactional(readOnly = true)
  public List<ShoppingListView> all(UUID userId) {
    return lists.findByUserIdAndDeletedAtIsNullOrderByUpdatedAtDescIdDesc(userId).stream()
        .map(this::view)
        .toList();
  }

  @Transactional(readOnly = true)
  public ShoppingListView get(UUID userId, UUID listId) {
    return view(
        lists
            .findByIdAndUserIdAndDeletedAtIsNull(listId, userId)
            .orElseThrow(ShoppingListService::notFound));
  }

  @Transactional
  public ShoppingListView create(UUID userId, String name) {
    ShoppingList list = lists.save(ShoppingList.create(userId, name(name), Instant.now(clock)));
    return view(list);
  }

  @Transactional
  public ShoppingListView rename(UUID userId, UUID listId, String name) {
    ShoppingList list = lock(userId, listId);
    list.rename(name(name), Instant.now(clock));
    return view(list);
  }

  @Transactional
  public void delete(UUID userId, UUID listId) {
    // A repeated DELETE is safe and does not reveal whether another user's list exists.
    lists.lockVisible(listId, userId).ifPresent(list -> list.delete(Instant.now(clock)));
  }

  @Transactional
  public ShoppingListView addItem(UUID userId, UUID listId, ItemInput input) {
    ShoppingList list = lock(userId, listId);
    List<ShoppingListItem> current = items.findByShoppingListIdOrderByPositionIndexAscIdAsc(listId);
    int nextPosition =
        current.stream().mapToInt(ShoppingListItem::getPositionIndex).max().orElse(-1) + 1;
    ShoppingListItem item = ShoppingListItem.create(listId, nextPosition, Instant.now(clock));
    describe(item, input);
    items.save(item);
    list.touch(Instant.now(clock));
    return view(list);
  }

  @Transactional
  public ShoppingListView updateItem(UUID userId, UUID listId, UUID itemId, ItemInput input) {
    ShoppingList list = lock(userId, listId);
    ShoppingListItem item =
        items
            .findByIdAndShoppingListId(itemId, listId)
            .orElseThrow(ShoppingListService::itemNotFound);
    describe(item, input);
    list.touch(Instant.now(clock));
    return view(list);
  }

  @Transactional
  public ShoppingListView removeItem(UUID userId, UUID listId, UUID itemId) {
    ShoppingList list = lock(userId, listId);
    ShoppingListItem item =
        items
            .findByIdAndShoppingListId(itemId, listId)
            .orElseThrow(ShoppingListService::itemNotFound);
    items.delete(item);
    items.flush();
    List<ShoppingListItem> remaining =
        items.findByShoppingListIdOrderByPositionIndexAscIdAsc(listId);
    Instant now = Instant.now(clock);
    for (int i = 0; i < remaining.size(); i++) remaining.get(i).position(i, now);
    list.touch(now);
    return view(list);
  }

  @Transactional
  public ShoppingListView reorder(UUID userId, UUID listId, List<UUID> orderedIds) {
    ShoppingList list = lock(userId, listId);
    List<ShoppingListItem> current = items.findByShoppingListIdOrderByPositionIndexAscIdAsc(listId);
    if (orderedIds == null
        || orderedIds.size() != current.size()
        || !new HashSet<>(orderedIds)
            .equals(
                current.stream()
                    .map(ShoppingListItem::getId)
                    .collect(java.util.stream.Collectors.toSet()))) {
      throw invalid("The order must contain every current item ID exactly once.");
    }
    java.util.Map<UUID, ShoppingListItem> byId =
        current.stream()
            .collect(java.util.stream.Collectors.toMap(ShoppingListItem::getId, item -> item));
    Instant now = Instant.now(clock);
    for (int i = 0; i < orderedIds.size(); i++) byId.get(orderedIds.get(i)).position(i, now);
    list.touch(now);
    return view(list);
  }

  public ShoppingList lock(UUID userId, UUID listId) {
    return lists.lockVisible(listId, userId).orElseThrow(ShoppingListService::notFound);
  }

  public List<ShoppingListItem> sourceItems(UUID listId) {
    return items.findByShoppingListIdOrderByPositionIndexAscIdAsc(listId);
  }

  private void describe(ShoppingListItem item, ItemInput input) {
    if (input == null) throw invalid("Item data is required.");
    if ((input.plannedQuantity() == null) != (input.plannedUnit() == null)) {
      throw invalid("Planned quantity and unit must be supplied together.");
    }
    UUID plannedUnitId =
        input.plannedUnit() == null ? null : units.require(input.plannedUnit()).id();
    if (input.skuId() != null && input.skuId().equals(item.getSkuId())) {
      if (conflicts(input.name(), item.getNameSnapshot())
          || conflicts(input.brand(), item.getBrandSnapshot())
          || conflicts(input.variant(), item.getVariantSnapshot())) {
        throw invalid("Provided identity differs from the item's saved SKU snapshot.");
      }
      item.describe(
          item.getSkuId(),
          item.getNameSnapshot(),
          item.getBrandSnapshot(),
          item.getVariantSnapshot(),
          item.getPackageQuantitySnapshot(),
          item.getPackageUnitIdSnapshot(),
          input.plannedQuantity(),
          plannedUnitId,
          Instant.now(clock));
      return;
    }
    SkuView sku =
        input.skuId() == null
            ? null
            : catalog.findActiveSku(input.skuId()).orElseThrow(SkuNotFoundException::new);
    if (sku != null
        && (conflicts(input.name(), sku.name())
            || conflicts(input.brand(), sku.brand())
            || conflicts(input.variant(), sku.variant()))) {
      throw invalid("Provided identity differs from the catalog SKU.");
    }
    String name = sku == null ? requiredName(input.name()) : sku.name();
    String brand = sku == null ? nullable(input.brand()) : sku.brand();
    String variant = sku == null ? nullable(input.variant()) : sku.variant();
    UUID packageUnitId =
        sku == null || sku.packageUnitCode() == null
            ? null
            : units.require(sku.packageUnitCode()).id();
    item.describe(
        sku == null ? null : sku.id(),
        name,
        brand,
        variant,
        sku == null ? null : sku.packageQuantity(),
        packageUnitId,
        input.plannedQuantity(),
        plannedUnitId,
        Instant.now(clock));
  }

  private ShoppingListView view(ShoppingList list) {
    return new ShoppingListView(
        list.getId(),
        list.getName(),
        list.getCreatedAt(),
        list.getUpdatedAt(),
        list.getLastUsedAt(),
        items.findByShoppingListIdOrderByPositionIndexAscIdAsc(list.getId()).stream()
            .map(
                item ->
                    new ShoppingListView.Item(
                        item.getId(),
                        item.getSkuId(),
                        item.getNameSnapshot(),
                        item.getBrandSnapshot(),
                        item.getVariantSnapshot(),
                        item.getPackageQuantitySnapshot(),
                        item.getPackageUnitIdSnapshot() == null
                            ? null
                            : units.byId(item.getPackageUnitIdSnapshot()).code(),
                        item.getPlannedQuantity(),
                        item.getPlannedUnitId() == null
                            ? null
                            : units.byId(item.getPlannedUnitId()).code(),
                        item.getPositionIndex(),
                        item.getCreatedAt(),
                        item.getUpdatedAt()))
            .toList());
  }

  private static String name(String value) {
    return requiredName(value);
  }

  private static String requiredName(String value) {
    if (value == null || value.isBlank()) throw invalid("Name is required.");
    return value.strip();
  }

  private static String nullable(String value) {
    return value == null || value.isBlank() ? null : value.strip();
  }

  private static boolean conflicts(String value, String expected) {
    return value != null && !Objects.equals(nullable(value), expected);
  }

  private static InvalidOperationException invalid(String detail) {
    return new InvalidOperationException("INVALID_SHOPPING_LIST", "Invalid shopping list", detail);
  }

  private static ResourceNotFoundException notFound() {
    return new ResourceNotFoundException(
        "SHOPPING_LIST_NOT_FOUND",
        "Shopping list not found",
        "The shopping list does not exist or is unavailable.");
  }

  private static ResourceNotFoundException itemNotFound() {
    return new ResourceNotFoundException(
        "SHOPPING_LIST_ITEM_NOT_FOUND",
        "Shopping list item not found",
        "The item does not belong to this shopping list.");
  }
}
