package com.mercado.backend.common.api;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Formats decimals for JSON responses. Money and quantities are sent as strings so clients never
 * parse them into binary floating point: money always has two decimals, quantities have no trailing
 * zeros.
 */
public final class Decimals {
  private Decimals() {}

  public static String money(BigDecimal amount) {
    return amount == null ? null : amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
  }

  public static String quantity(BigDecimal quantity) {
    return quantity == null ? null : quantity.stripTrailingZeros().toPlainString();
  }
}
