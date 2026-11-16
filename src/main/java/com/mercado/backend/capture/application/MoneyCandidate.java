package com.mercado.backend.capture.application;

import java.math.BigDecimal;

/**
 * A money amount found in the OCR text.
 *
 * @param line the line holding the amount (for split cents, the line of the integer part)
 * @param start offset of the amount in {@code line.text()}
 * @param end offset just after the amount in {@code line.text()}
 * @param unit the basis printed with the amount, or null when it is not a unit price
 * @param per100 true when the label prices 100 g or 100 ml; {@link #unitAmount()} scales it
 * @param role {@code FROM} or {@code TO} in a "de X por Y" offer, otherwise {@code NONE}
 * @param superscript true when the cents were printed apart from the integer part
 * @param inferredCents true when no separator was read and the last two digits were taken as cents
 */
public record MoneyCandidate(
    BigDecimal amount,
    TextLine line,
    int start,
    int end,
    boolean currencySymbol,
    PriceUnit unit,
    boolean per100,
    boolean member,
    OfferRole role,
    boolean superscript,
    boolean inferredCents) {

  public enum OfferRole {
    NONE,
    FROM,
    TO
  }

  public boolean isUnitPrice() {
    return unit != null;
  }

  /** The unit price per KG or L; a price per 100 g or 100 ml is multiplied by ten. */
  public BigDecimal unitAmount() {
    return per100 ? amount.multiply(BigDecimal.TEN) : amount;
  }

  public double relHeight() {
    return line.relHeight();
  }
}
