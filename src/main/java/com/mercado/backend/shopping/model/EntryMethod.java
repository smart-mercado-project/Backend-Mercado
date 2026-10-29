package com.mercado.backend.shopping.model;

/** How the identity of a cart line (name, brand, contents) was filled in. */
public enum EntryMethod {
  MANUAL,
  BARCODE,
  CATALOG_SEARCH,
  HISTORY,
  SHELF_LABEL,
  PRODUCE_SIGN
}
