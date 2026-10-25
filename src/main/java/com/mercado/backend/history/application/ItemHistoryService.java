package com.mercado.backend.history.application;

import com.mercado.backend.history.repository.ItemHistoryRepository;
import com.mercado.backend.measurement.application.MeasurementUnitCatalog;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Items the shopper bought before, with the last price they paid. The price is a dated reference
 * for the shopper to confirm, never a current price.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ItemHistoryService {
  public static final int MAX_RESULTS = 50;

  private final ItemHistoryRepository history;
  private final MeasurementUnitCatalog units;

  public List<HistoryItem> find(UUID userId, String query, Sort sort, int limit) {
    return history
        .find(userId, query, sort == Sort.FREQUENT, Math.clamp(limit, 1, MAX_RESULTS))
        .stream()
        .map(
            row ->
                new HistoryItem(
                    row.skuId(),
                    row.name(),
                    row.brand(),
                    row.variant(),
                    row.packageQuantity(),
                    row.packageUnitId() == null ? null : units.byId(row.packageUnitId()).code(),
                    row.lastPriceAmount(),
                    units.byId(row.lastPriceUnitId()).code(),
                    row.lastPriceObservedAt(),
                    row.timesPurchased(),
                    row.lastPurchasedAt()))
        .toList();
  }

  public enum Sort {
    RECENT,
    FREQUENT
  }

  public record HistoryItem(
      UUID skuId,
      String name,
      String brand,
      String variant,
      BigDecimal packageQuantity,
      String packageUnitCode,
      BigDecimal lastPriceAmount,
      String lastPriceUnitCode,
      Instant lastPriceObservedAt,
      long timesPurchased,
      Instant lastPurchasedAt) {}
}
