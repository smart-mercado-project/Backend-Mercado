package com.mercado.backend.support;

import java.util.concurrent.atomic.AtomicLong;

/** Generates valid, unique GTIN-13 codes so tests sharing a database never collide. */
public final class TestGtins {
  private static final AtomicLong SEQUENCE = new AtomicLong(System.nanoTime() % 1_000_000_000L);

  private TestGtins() {}

  public static String next() {
    String body = "789" + String.format("%09d", SEQUENCE.incrementAndGet() % 1_000_000_000L);
    return body + checkDigit(body);
  }

  /** Check digit for the given digits without check digit. */
  public static int checkDigit(String withoutCheck) {
    int sum = 0;
    for (int i = 0; i < withoutCheck.length(); i++) {
      int digit = withoutCheck.charAt(withoutCheck.length() - 1 - i) - '0';
      sum += (i % 2 == 0) ? digit * 3 : digit;
    }
    return (10 - sum % 10) % 10;
  }

  public static String withCheckDigit(String withoutCheck) {
    return withoutCheck + checkDigit(withoutCheck);
  }
}
