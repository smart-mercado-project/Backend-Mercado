package com.mercado.backend.history.application;

import com.mercado.backend.common.application.ResourceConflictException;

public class EmptyCartException extends ResourceConflictException {
  public EmptyCartException() {
    super("EMPTY_CART", "Cart is empty", "Add at least one item before completing the purchase.");
  }
}
