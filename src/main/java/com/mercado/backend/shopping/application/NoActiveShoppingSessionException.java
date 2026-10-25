package com.mercado.backend.shopping.application;

import com.mercado.backend.common.application.ResourceNotFoundException;

public class NoActiveShoppingSessionException extends ResourceNotFoundException {
  public NoActiveShoppingSessionException() {
    super(
        "NO_ACTIVE_SHOPPING_SESSION",
        "No active shopping session",
        "The user has no shopping session in progress.");
  }
}
