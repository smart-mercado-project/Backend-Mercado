package com.mercado.backend.capture.application;

import java.math.BigDecimal;
import java.util.List;

/**
 * What an interpreter read, after validation and before checks: candidate prices in preference
 * order, the printed unit price, product fields, and the flags that limit confidence.
 *
 * @param packageUnit a Mercadô unit code: {@code G}, {@code KG}, {@code ML}, {@code L} or {@code
 *     UNIT}
 * @param ambiguous two product prices of similar print size and no rule to choose between them
 * @param inferredCents the main price was read without a decimal separator
 * @param unitAssumed a produce sign gave no unit, so the price is assumed to be per kilogram
 */
public record ResolvedLabel(
    List<Price> prices,
    UnitPrice unitPrice,
    String name,
    String brand,
    BigDecimal packageQuantity,
    String packageUnit,
    String gtin,
    boolean multibuy,
    boolean ambiguous,
    boolean inferredCents,
    boolean unitAssumed) {

  /** {@code inText} is false for a model price that the OCR text does not support. */
  public record Price(BigDecimal amount, PriceType type, boolean inText) {}

  public record UnitPrice(BigDecimal amount, PriceUnit unit) {}

  public static ResolvedLabel empty(String gtin, boolean multibuy) {
    return new ResolvedLabel(
        List.of(), null, null, null, null, null, gtin, multibuy, false, false, false);
  }
}
