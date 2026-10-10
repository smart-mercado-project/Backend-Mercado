package com.mercado.backend.shopping.application;

import com.mercado.backend.common.application.ResourceConflictException;

public class ActiveShoppingSessionExistsException extends ResourceConflictException {
  public ActiveShoppingSessionExistsException() {
    super(
        "ACTIVE_SHOPPING_SESSION_EXISTS",
        "Shopping session already active",
        "Complete or cancel the current shopping session before starting another.");
  }
}
