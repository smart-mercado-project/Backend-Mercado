package com.mercado.backend.shopping.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "session_list_items")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SessionListItem {
  @Id private UUID id;

  @Column(name = "shopping_session_id", nullable = false)
  private UUID shoppingSessionId;

  @Column(name = "shopping_list_item_id")
  private UUID shoppingListItemId;

  @Column(name = "name_snapshot", nullable = false, length = 200)
  private String nameSnapshot;

  @Column(name = "sku_id_snapshot")
  private UUID skuIdSnapshot;

  @Column(name = "brand_snapshot", length = 120)
  private String brandSnapshot;

  @Column(name = "variant_snapshot", length = 160)
  private String variantSnapshot;

  @Column(name = "package_quantity_snapshot", precision = 18, scale = 6)
  private BigDecimal packageQuantitySnapshot;

  @Column(name = "package_unit_id_snapshot")
  private UUID packageUnitIdSnapshot;

  @Column(name = "position_index_snapshot", nullable = false)
  private int positionIndexSnapshot;

  @Column(name = "planned_quantity_snapshot", precision = 18, scale = 6)
  private BigDecimal plannedQuantitySnapshot;

  @Column(name = "planned_unit_id_snapshot")
  private UUID plannedUnitIdSnapshot;

  @Enumerated(EnumType.STRING)
  @Column(name = "checklist_status", nullable = false, length = 16)
  private ChecklistStatus checklistStatus;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  public static SessionListItem copy(
      UUID sessionId, com.mercado.backend.planning.model.ShoppingListItem source, Instant now) {
    SessionListItem item = new SessionListItem();
    item.id = UUID.randomUUID();
    item.shoppingSessionId = sessionId;
    item.shoppingListItemId = source.getId();
    item.skuIdSnapshot = source.getSkuId();
    item.nameSnapshot = source.getNameSnapshot();
    item.brandSnapshot = source.getBrandSnapshot();
    item.variantSnapshot = source.getVariantSnapshot();
    item.packageQuantitySnapshot = source.getPackageQuantitySnapshot();
    item.packageUnitIdSnapshot = source.getPackageUnitIdSnapshot();
    item.plannedQuantitySnapshot = source.getPlannedQuantity();
    item.plannedUnitIdSnapshot = source.getPlannedUnitId();
    item.positionIndexSnapshot = source.getPositionIndex();
    item.checklistStatus = ChecklistStatus.PENDING;
    item.createdAt = now;
    return item;
  }

  public void status(ChecklistStatus status) {
    this.checklistStatus = status;
  }
}
