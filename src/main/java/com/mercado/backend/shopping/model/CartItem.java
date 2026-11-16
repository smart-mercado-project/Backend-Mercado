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
import java.util.Objects;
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

  @Column(name = "produce_item_id")
  private UUID produceItemId;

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

  @Enumerated(EnumType.STRING)
  @Column(name = "entry_method", nullable = false, length = 16)
  private EntryMethod entryMethod;

  @Enumerated(EnumType.STRING)
  @Column(name = "price_source", nullable = false, length = 16)
  private CartPriceSource priceSource;

  @Column(name = "added_at", nullable = false)
  private Instant addedAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  @Version
  @Column(nullable = false)
  private long version;

  /** A null {@code id} gets a generated one; a client-chosen ID must be checked by the caller. */
  public static CartItem create(
      UUID id,
      UUID shoppingSessionId,
      UUID sessionListItemId,
      CartItemDetails details,
      UUID produceItemId,
      EntryMethod entryMethod,
      CartPriceSource priceSource,
      Instant now) {
    if (produceItemId != null && details.skuId() != null) {
      throw new IllegalArgumentException("A cart line names a SKU or a produce item, not both");
    }
    CartItem item = new CartItem();
    item.id = id == null ? UUID.randomUUID() : id;
    item.shoppingSessionId = Objects.requireNonNull(shoppingSessionId, "session is required");
    item.sessionListItemId = sessionListItemId;
    item.produceItemId = produceItemId;
    item.entryMethod = Objects.requireNonNull(entryMethod, "entry method is required");
    item.priceSource = Objects.requireNonNull(priceSource, "price source is required");
    item.status = CartItemStatus.ACTIVE;
    item.addedAt = now;
    item.apply(details, now);
    return item;
  }

  public boolean isActive() {
    return status == CartItemStatus.ACTIVE;
  }

  public boolean isRemoved() {
    return status == CartItemStatus.REMOVED;
  }

  public CartItemDetails details() {
    return new CartItemDetails(
        skuId,
        nameSnapshot,
        brandSnapshot,
        variantSnapshot,
        packageQuantitySnapshot,
        packageUnitIdSnapshot,
        quantity,
        quantityUnitId,
        priceAmount,
        priceBasisUnitId);
  }

  /**
   * Applies edited details. A requested price source wins; otherwise a changed price counts as a
   * shopper correction and becomes {@link CartPriceSource#MANUAL}, while an unchanged price keeps
   * its source.
   */
  public void update(CartItemDetails details, CartPriceSource requestedPriceSource, Instant now) {
    requireActive();
    if (!Objects.equals(details.skuId(), skuId)) {
      throw new IllegalArgumentException("The catalog SKU of a cart item cannot change");
    }
    if (requestedPriceSource != null) {
      priceSource = requestedPriceSource;
    } else if (details.priceAmount().compareTo(priceAmount) != 0) {
      priceSource = CartPriceSource.MANUAL;
    }
    apply(details, now);
  }

  /** Names a manual line after a produce item. */
  public void nameProduce(UUID produceItemId, Instant now) {
    requireActive();
    if (skuId != null) {
      throw new IllegalStateException("A catalog line cannot name a produce item");
    }
    this.produceItemId = Objects.requireNonNull(produceItemId, "produce item is required");
    this.updatedAt = now;
  }

  public void link(UUID sessionListItemId, Instant now) {
    requireActive();
    this.sessionListItemId = sessionListItemId;
    this.updatedAt = now;
  }

  public void remove(Instant now) {
    requireActive();
    status = CartItemStatus.REMOVED;
    updatedAt = now;
  }

  /** Marks this line as replaced by a substitution. */
  public void replace(Instant now) {
    requireActive();
    status = CartItemStatus.REPLACED;
    updatedAt = now;
  }

  /** Restores a replaced line when its substitution is reverted. */
  public void restore(Instant now) {
    if (status != CartItemStatus.REPLACED) {
      throw new IllegalStateException("Only a replaced cart item can be restored");
    }
    status = CartItemStatus.ACTIVE;
    updatedAt = now;
  }

  private void apply(CartItemDetails details, Instant now) {
    skuId = details.skuId();
    nameSnapshot = details.name();
    brandSnapshot = details.brand();
    variantSnapshot = details.variant();
    packageQuantitySnapshot = details.packageQuantity();
    packageUnitIdSnapshot = details.packageUnitId();
    quantity = details.quantity();
    quantityUnitId = details.quantityUnitId();
    priceAmount = details.priceAmount();
    priceBasisQuantity = BigDecimal.ONE;
    priceBasisUnitId = details.priceUnitId();
    updatedAt = now;
  }

  private void requireActive() {
    if (!isActive()) {
      throw new IllegalStateException("Cart item " + id + " is " + status);
    }
  }
}
