package com.mercado.backend.shopping.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "cart_items")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CartItem {
  @Id private UUID id;

  @Column(name = "shopping_session_id", nullable = false)
  private UUID shoppingSessionId;

  @Column(name = "sku_id")
  private UUID skuId;

  @Column(name = "session_list_item_id")
  private UUID sessionListItemId;

  @Column(name = "price_observation_id")
  private UUID priceObservationId;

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

  @Column(nullable = false, precision = 18, scale = 6)
  private BigDecimal quantity;

  @Column(name = "quantity_unit_id", nullable = false)
  private UUID quantityUnitId;

  @Column(name = "price_amount", nullable = false, precision = 14, scale = 2)
  private BigDecimal priceAmount;

  @Column(name = "price_basis_quantity", nullable = false, precision = 18, scale = 6)
  private BigDecimal priceBasisQuantity;

  @Column(name = "price_basis_unit_id", nullable = false)
  private UUID priceBasisUnitId;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  private CartItemStatus status;

  @Column(name = "added_at", nullable = false)
  private Instant addedAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  @Version
  @Column(nullable = false)
  private long version;
}
