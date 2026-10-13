package com.mercado.backend.shopping.application;

import com.mercado.backend.common.application.InvalidOperationException;

public class InvalidCartItemException extends InvalidOperationException {
  public InvalidCartItemException(String detail) {
    super("INVALID_CART_ITEM", "Invalid cart item", detail);
  }
}
