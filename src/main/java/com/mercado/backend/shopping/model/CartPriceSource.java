package com.mercado.backend.shopping.model;

/** How the price of a cart line was filled in; read from a label or typed by the shopper. */
public enum CartPriceSource {
  MANUAL,
  SHELF_LABEL,
  PRODUCE_SIGN
}
