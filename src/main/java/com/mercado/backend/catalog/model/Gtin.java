package com.mercado.backend.catalog.model;

import java.util.Objects;

/**
 * A validated GTIN (Global Trade Item Number). The original digits are kept as supplied; {@link
 * #normalized()} is the 14-digit form used for lookup and deduplication.
 *
 * <p>Restricted-circulation numbers are rejected because they are not globally unique: GS1 prefixes
 * 020–029 and 200–299 (variable-measure and in-store codes, such as scale labels, including UPC-A
 * number system 2), prefixes 040–049 (in-store use), and GTIN-8 codes starting with 0 or 2.
 */
public final class Gtin {
  private final String value;
  private final String normalized;

  private Gtin(String value) {
    this.value = value;
    this.normalized = "0".repeat(14 - value.length()) + value;
  }

  /** Parses a scanned or typed code, ignoring surrounding whitespace. */
  public static Gtin parse(String raw) {
    if (raw == null) {
      throw new IllegalArgumentException("A barcode is required.");
    }
    String digits = raw.strip();
    if (!digits.matches("\\d+")) {
      throw new IllegalArgumentException("A barcode contains only digits.");
    }
    int length = digits.length();
    if (length != 8 && length != 12 && length != 13 && length != 14) {
      throw new IllegalArgumentException("A barcode has 8, 12, 13, or 14 digits.");
    }
    if (!hasValidCheckDigit(digits)) {
      throw new IllegalArgumentException("The barcode check digit is invalid.");
    }
    if (isRestrictedCirculation(digits)) {
      throw new IllegalArgumentException(
          "Store-internal and variable-weight codes are not global product codes.");
    }
    return new Gtin(digits);
  }

  public String value() {
    return value;
  }

  public String normalized() {
    return normalized;
  }

  public IdentifierType type() {
    return switch (value.length()) {
      case 8 -> IdentifierType.GTIN_8;
      case 12 -> IdentifierType.GTIN_12;
      case 13 -> IdentifierType.GTIN_13;
      default -> IdentifierType.GTIN_14;
    };
  }

  private static boolean hasValidCheckDigit(String digits) {
    int sum = 0;
    int last = digits.length() - 1;
    for (int i = 0; i < last; i++) {
      int digit = digits.charAt(last - 1 - i) - '0';
      sum += (i % 2 == 0) ? digit * 3 : digit;
    }
    int expected = (10 - (sum % 10)) % 10;
    return expected == digits.charAt(last) - '0';
  }

  private static boolean isRestrictedCirculation(String digits) {
    if (digits.length() == 8) {
      return digits.charAt(0) == '0' || digits.charAt(0) == '2';
    }
    if (digits.length() == 14 && digits.charAt(0) != '0') {
      return false;
    }
    String ean13 = digits.length() == 14 ? digits.substring(1) : padTo13(digits);
    return ean13.charAt(0) == '2' || ean13.startsWith("02") || ean13.startsWith("04");
  }

  private static String padTo13(String digits) {
    return "0".repeat(13 - digits.length()) + digits;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof Gtin gtin && normalized.equals(gtin.normalized);
  }

  @Override
  public int hashCode() {
    return Objects.hash(normalized);
  }

  @Override
  public String toString() {
    return value;
  }
}
