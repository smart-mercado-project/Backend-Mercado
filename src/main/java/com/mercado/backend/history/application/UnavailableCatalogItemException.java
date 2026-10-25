package com.mercado.backend.history.application;

import com.mercado.backend.common.application.ResourceConflictException;
import java.util.UUID;

/** Prevents a legacy or deactivated SKU from producing another purchase and price observation. */
public final class UnavailableCatalogItemException extends ResourceConflictException {
  public UnavailableCatalogItemException(UUID itemId) {
    super(
        "CATALOG_ITEM_UNAVAILABLE",
        "Catalog item unavailable",
        "Cart item "
            + itemId
            + " references an unavailable catalog product. Remove and add it again.");
  }
}
