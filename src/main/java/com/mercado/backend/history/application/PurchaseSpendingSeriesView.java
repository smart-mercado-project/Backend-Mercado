package com.mercado.backend.history.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Application-layer view for {@code GET /api/purchases/spending-series}. Monetary values use exact
 * 2-decimal {@link BigDecimal} arithmetic derived from stored {@code purchase_lines}.
 */
public record PurchaseSpendingSeriesView(
    LocalDate from,
    LocalDate to,
    String timeZone,
    Granularity granularity,
    String currency,
    boolean enoughData,
    BigDecimal totalSpent,
    BigDecimal averagePerBucket,
    List<Bucket> buckets) {

  public enum Granularity {
    DAY,
    WEEK,
    MONTH
  }

  public record Bucket(
      LocalDate start, LocalDate end, boolean partial, BigDecimal totalSpent, long purchaseCount) {}
}
