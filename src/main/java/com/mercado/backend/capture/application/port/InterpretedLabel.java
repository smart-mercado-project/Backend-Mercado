package com.mercado.backend.capture.application.port;

import com.mercado.backend.capture.application.LabelKind;
import com.mercado.backend.capture.application.PriceType;
import com.mercado.backend.capture.application.PriceUnit;
import java.math.BigDecimal;
import java.util.List;

/**
 * What an external interpreter claims the label says, before any check. Absent fields are null.
 *
 * @param packageUnit a Mercadô unit code: {@code G}, {@code KG}, {@code ML}, {@code L} or {@code
 *     UNIT}
 * @param barcode the digits of a printed product code
 * @param notALabel the interpreter judged the input not to be a price label or sign
 * @param kind what the interpreter judged the label to be, when it was asked to decide; or null
 */
public record InterpretedLabel(
    boolean notALabel,
    List<Price> prices,
    UnitPrice unitPrice,
    String name,
    String brand,
    BigDecimal packageQuantity,
    String packageUnit,
    String barcode,
    boolean multibuy,
    LabelKind kind) {

  public InterpretedLabel(
      boolean notALabel,
      List<Price> prices,
      UnitPrice unitPrice,
      String name,
      String brand,
      BigDecimal packageQuantity,
      String packageUnit,
      String barcode,
      boolean multibuy) {
    this(
        notALabel,
        prices,
        unitPrice,
        name,
        brand,
        packageQuantity,
        packageUnit,
        barcode,
        multibuy,
        null);
  }

  public record Price(BigDecimal amount, PriceType type) {}

  public record UnitPrice(BigDecimal amount, PriceUnit unit) {}
}
