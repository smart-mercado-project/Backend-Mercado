package com.mercado.backend.planning.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "shopping_list_items")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ShoppingListItem {
  @Id private UUID id;

  @Column(name = "shopping_list_id", nullable = false)
  private UUID shoppingListId;

  @Column(name = "sku_id")
  private UUID skuId;

  @Column(name = "name_snapshot", nullable = false, length = 200)
  private String nameSnapshot;

  @Column(name = "brand_snapshot", length = 120)
  private String brandSnapshot;

  @Column(name = "variant_snapshot", length = 160)
  private String variantSnapshot;

  @Column(name = "package_quantity_snapshot", precision = 18, scale = 6)
  private BigDecimal packageQuantitySnapshot;

  @Column(name = "package_unit_id_snapshot")
  private UUID packageUnitIdSnapshot;

  @Column(name = "planned_quantity", precision = 18, scale = 6)
  private BigDecimal plannedQuantity;

  @Column(name = "planned_unit_id")
  private UUID plannedUnitId;

  @Column(name = "position_index", nullable = false)
  private int positionIndex;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  public static ShoppingListItem create(UUID listId, int position, Instant now) {
    ShoppingListItem item = new ShoppingListItem();
    item.id = UUID.randomUUID();
    item.shoppingListId = listId;
    item.positionIndex = position;
    item.createdAt = now;
    item.updatedAt = now;
    return item;
  }

  public void describe(
      UUID skuId,
      String name,
      String brand,
      String variant,
      BigDecimal packageQuantity,
      UUID packageUnitId,
      BigDecimal plannedQuantity,
      UUID plannedUnitId,
      Instant now) {
    this.skuId = skuId;
    this.nameSnapshot = name;
    this.brandSnapshot = brand;
    this.variantSnapshot = variant;
    this.packageQuantitySnapshot = packageQuantity;
    this.packageUnitIdSnapshot = packageUnitId;
    this.plannedQuantity = plannedQuantity;
    this.plannedUnitId = plannedUnitId;
    this.updatedAt = now;
  }

  public void position(int position, Instant now) {
    this.positionIndex = position;
    this.updatedAt = now;
  }
}
