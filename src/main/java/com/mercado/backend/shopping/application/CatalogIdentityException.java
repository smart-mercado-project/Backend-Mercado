package com.mercado.backend.shopping.application;

import com.mercado.backend.common.application.ResourceConflictException;

/** A cart request cannot change the identity of a catalog presentation. */
public final class CatalogIdentityException extends ResourceConflictException {
  private CatalogIdentityException(String code, String detail) {
    super(code, "Catalog identity is read-only", detail);
  }

  public static CatalogIdentityException mismatch() {
    return new CatalogIdentityException(
        "CATALOG_IDENTITY_MISMATCH",
        "The submitted description differs from the catalog SKU. Reload the product or add a manual item without its SKU or barcode.");
  }

  public static CatalogIdentityException readOnly() {
    return new CatalogIdentityException(
        "CATALOG_IDENTITY_READ_ONLY",
        "A catalog item's name, brand, variant, and package content cannot be edited in the cart. Add a manual item if the catalog product is wrong.");
  }
}
