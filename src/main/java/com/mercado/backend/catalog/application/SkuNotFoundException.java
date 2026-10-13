package com.mercado.backend.catalog.application;

import com.mercado.backend.common.application.ResourceNotFoundException;

public class SkuNotFoundException extends ResourceNotFoundException {
  public SkuNotFoundException() {
    super("SKU_NOT_FOUND", "Product not found", "No active catalog product has this identifier.");
  }
}
