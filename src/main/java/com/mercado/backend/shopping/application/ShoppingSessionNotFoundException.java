package com.mercado.backend.shopping.application;

import com.mercado.backend.common.application.ResourceNotFoundException;

public class ShoppingSessionNotFoundException extends ResourceNotFoundException {
  public ShoppingSessionNotFoundException() {
    super(
        "SHOPPING_SESSION_NOT_FOUND",
        "Shopping session not found",
        "No shopping session with this identifier exists for the user.");
  }
}
