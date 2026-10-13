package com.mercado.backend.shopping.model;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;

/**
 * The editable content of a cart line. The price applies to one unit of {@code priceUnitId}; the
 * stored price basis quantity is always 1.
 */
public record CartItemDetails(
    UUID skuId,
    String name,
    String brand,
    String variant,
    BigDecimal packageQuantity,
    UUID packageUnitId,
    BigDecimal quantity,
    UUID quantityUnitId,
    BigDecimal priceAmount,
    UUID priceUnitId) {

  public CartItemDetails {
    if (name == null || name.isBlank() || name.length() > 200) {
      throw new IllegalArgumentException("name is required and has at most 200 characters");
    }
    if ((packageQuantity == null) != (packageUnitId == null)) {
      throw new IllegalArgumentException("package quantity and unit go together");
    }
    if (packageQuantity != null && packageQuantity.signum() <= 0) {
      throw new IllegalArgumentException("package quantity must be positive");
    }
    Objects.requireNonNull(quantityUnitId, "quantity unit is required");
    Objects.requireNonNull(priceUnitId, "price unit is required");
    if (quantity == null || quantity.signum() <= 0) {
      throw new IllegalArgumentException("quantity must be positive");
    }
    if (priceAmount == null || priceAmount.signum() < 0 || priceAmount.scale() > 2) {
      throw new IllegalArgumentException("price must be a nonnegative amount with two decimals");
    }
  }
}
