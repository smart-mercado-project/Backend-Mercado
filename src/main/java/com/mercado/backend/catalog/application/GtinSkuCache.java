package com.mercado.backend.catalog.application;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.mercado.backend.catalog.model.Gtin;
import java.time.Duration;
import java.util.Optional;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Selectable SKUs by barcode, kept for a short while so a code scanned again skips the database.
 * Only found SKUs are kept: an unknown code can become known at any moment. Whatever stores a SKU
 * or its barcode calls {@link #forget(Gtin)}, and the expiry bounds anything else.
 */
@Component
public class GtinSkuCache {
  private static final Duration EXPIRY = Duration.ofMinutes(10);
  private static final long MAX_CODES = 50_000;

  private final Cache<String, SkuView> skus =
      Caffeine.newBuilder().expireAfterWrite(EXPIRY).maximumSize(MAX_CODES).build();

  /** The cached SKU for a barcode, or what {@code load} finds, which is kept when found. */
  public Optional<SkuView> get(Gtin gtin, Supplier<Optional<SkuView>> load) {
    SkuView cached = skus.getIfPresent(gtin.normalized());
    if (cached != null) {
      return Optional.of(cached);
    }
    Optional<SkuView> loaded = load.get();
    loaded.ifPresent(sku -> skus.put(gtin.normalized(), sku));
    return loaded;
  }

  /**
   * Drops a barcode now and, inside a transaction, again after it commits, so a read that races the
   * commit cannot keep the old SKU.
   */
  public void forget(Gtin gtin) {
    skus.invalidate(gtin.normalized());
    if (TransactionSynchronizationManager.isSynchronizationActive()) {
      TransactionSynchronizationManager.registerSynchronization(
          new TransactionSynchronization() {
            @Override
            public void afterCommit() {
              skus.invalidate(gtin.normalized());
            }
          });
    }
  }
}
