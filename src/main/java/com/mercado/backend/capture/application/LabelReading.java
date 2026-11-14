package com.mercado.backend.capture.application;

import com.mercado.backend.catalog.application.SkuView;
import java.math.BigDecimal;
import java.util.List;

/**
 * The interpretation returned to the client. Nothing in it is stored: the shopper confirms or edits
 * the fields before adding a cart line.
 *
 * @param productMatch null unless the request named an active scanned SKU
 * @param produceMatch the produce item a sign names, or null
 * @param catalogProduct the catalog product the label's code names, or null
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
    ProduceItemView produceMatch,
    CatalogProduct catalogProduct) {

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
        match,
        catalogProduct);
  }

  public LabelReading withCatalogProduct(CatalogProduct product) {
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
        produceMatch,
        product);
  }

  /**
   * The catalog product a code on the label names.
   *
   * @param barcode the code as printed
   * @param source where the code came from
   */
  public record CatalogProduct(String barcode, CodeSource source, SkuView sku) {}

  /** Where the code that named a catalog product came from. */
  public enum CodeSource {
    /** The barcode the device read in the photo. */
    PRINTED_CODE,
    /** The GTIN read in the label's text. */
    LABEL_TEXT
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
