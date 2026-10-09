package com.mercado.backend.catalog.application;

import com.mercado.backend.catalog.model.Gtin;
import com.mercado.backend.common.application.InvalidOperationException;

public class InvalidGtinException extends InvalidOperationException {
  private InvalidGtinException(String detail) {
    super("INVALID_GTIN", "Invalid barcode", detail);
  }

  /** Parses a barcode, translating validation failures into INVALID_GTIN. */
  public static Gtin parse(String barcode) {
    try {
      return Gtin.parse(barcode);
    } catch (IllegalArgumentException exception) {
      throw new InvalidGtinException(exception.getMessage());
    }
  }
}
