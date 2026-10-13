package com.mercado.backend.history.application;

import com.mercado.backend.common.application.ResourceNotFoundException;

public class PurchaseNotFoundException extends ResourceNotFoundException {
  public PurchaseNotFoundException() {
    super(
        "PURCHASE_NOT_FOUND",
        "Purchase not found",
        "No purchase with this identifier exists for the user.");
  }
}
