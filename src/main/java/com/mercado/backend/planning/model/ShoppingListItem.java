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
}
