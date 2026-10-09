package com.mercado.backend.shopping.application;

import com.mercado.backend.common.application.ResourceConflictException;

public class ShoppingSessionNotActiveException extends ResourceConflictException {
  public ShoppingSessionNotActiveException() {
    super(
        "SHOPPING_SESSION_NOT_ACTIVE",
        "Shopping session is not active",
        "The shopping session is completed or cancelled and can no longer change.");
  }
}
