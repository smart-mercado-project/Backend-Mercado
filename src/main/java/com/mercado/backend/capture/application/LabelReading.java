package com.mercado.backend.capture.application;

import java.math.BigDecimal;
import java.util.List;

/**
 * The interpretation returned to the client. Nothing in it is stored: the shopper confirms or edits
 * the fields before adding a cart line.
 *
 * @param productMatch null unless the request named the scanned SKU
 */
public record LabelReading(
    LabelKind kind,
    Interpreter interpreter,
    String interpreterVersion,
    Confidence confidence,
    List<Price> prices,
    ResolvedLabel.UnitPrice unitPrice,
    String name,
    String brand,
    BigDecimal packageQuantity,
    String packageUnit,
    String gtin,
    Check priceConsistency,
    Check productMatch,
    List<Warning> warnings) {

  public enum Interpreter {
    LLM,
    RULES
  }

  public enum Confidence {
    HIGH,
    MEDIUM,
    LOW,
    NONE
  }

  public enum Check {
    MATCHES,
    MISMATCH,
    UNKNOWN
  }

  /** Declared in the order clients receive them. */
  public enum Warning {
    PRODUCT_MISMATCH,
    PRICE_INCONSISTENT,
    PRICE_NOT_IN_TEXT,
    MULTIBUY_NOT_APPLIED,
    MEMBER_PRICE_PRESENT
  }

  public record Price(BigDecimal amount, PriceType type, boolean selected) {}
}
