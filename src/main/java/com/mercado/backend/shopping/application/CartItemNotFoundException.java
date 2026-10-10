package com.mercado.backend.shopping.application;

import com.mercado.backend.common.application.ResourceNotFoundException;

public class CartItemNotFoundException extends ResourceNotFoundException {
  public CartItemNotFoundException() {
    super(
        "CART_ITEM_NOT_FOUND",
        "Cart item not found",
        "No active cart item with this identifier exists in the shopping session.");
  }
}
