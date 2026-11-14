package com.mercado.backend.capture.application;

import java.math.BigDecimal;
import java.util.List;

/**
 * The interpretation returned to the client. Nothing in it is stored: the shopper confirms or edits
 * the fields before adding a cart line.
 *
 * @param productMatch null unless the request named the scanned SKU
 * @param produceMatch the produce item a sign names, or null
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
    List<Warning> warnings,
    ProduceItemView produceMatch) {

  public LabelReading withProduceMatch(ProduceItemView match) {
    return new LabelReading(
        kind,
        interpreter,
        interpreterVersion,
        confidence,
        prices,
        unitPrice,
        name,
        brand,
        packageQuantity,
        packageUnit,
        gtin,
        priceConsistency,
        productMatch,
        warnings,
        match);
  }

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
