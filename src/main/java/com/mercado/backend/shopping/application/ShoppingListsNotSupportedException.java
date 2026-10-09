package com.mercado.backend.shopping.application;

import com.mercado.backend.common.application.InvalidOperationException;

public class ShoppingListsNotSupportedException extends InvalidOperationException {
  public ShoppingListsNotSupportedException() {
    super(
        "SHOPPING_LISTS_NOT_SUPPORTED",
        "Shopping lists are not available yet",
        "Starting from a shopping list and linking checklist items are not supported yet.");
  }
}
