package com.mercado.backend.shopping.model;

/** How the identity of a cart line (name, brand, contents) was filled in. */
public enum EntryMethod {
  MANUAL,
  BARCODE,
  CATALOG_SEARCH,
  HISTORY,
  SHELF_LABEL,
  PRODUCE_SIGN,
  /** Picked from the produce list. */
  PRODUCE_LIST,
  /** Recognized from a photo of the produce. */
  PRODUCE_CAMERA
}
