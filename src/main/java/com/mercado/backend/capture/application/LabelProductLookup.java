package com.mercado.backend.capture.application;

import com.mercado.backend.capture.application.LabelReading.CatalogProduct;
import com.mercado.backend.capture.application.LabelReading.CodeSource;
import com.mercado.backend.catalog.application.CatalogLookupService;
import com.mercado.backend.catalog.application.SkuView;
import com.mercado.backend.catalog.model.Gtin;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Component;

/**
 * Finds the catalog product a code on a label names, the way a barcode scan does, while the label
 * is being read. A reading waits for it at most {@code app.capture.catalog-lookup-timeout}; a
 * slower lookup is not cancelled, so what it finds is in the catalog for the next scan. Logs never
 * contain the code.
 */
@Slf4j
@Component
public class LabelProductLookup implements DisposableBean {
  private final CatalogLookupService lookups;
  private final Duration timeout;
  private final MeterRegistry meters;
  private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

  public LabelProductLookup(
      CatalogLookupService lookups, CaptureProperties properties, MeterRegistry meters) {
    this.lookups = lookups;
    this.timeout = properties.catalogLookupTimeout();
    this.meters = meters;
  }

  /** A lookup in flight for one code, used by one reading. */
  public static final class Pending {
    private final Gtin gtin;
    private final CodeSource source;
    private final long startedAt;
    private final CompletableFuture<Optional<SkuView>> answer;
    private Optional<CatalogProduct> awaited;

    private Pending(
        Gtin gtin, CodeSource source, long startedAt, CompletableFuture<Optional<SkuView>> answer) {
      this.gtin = gtin;
      this.source = source;
      this.startedAt = startedAt;
      this.answer = answer;
    }

    public CodeSource source() {
      return source;
    }

    /** Whether this lookup is for the given code, however it is written. */
    boolean isFor(String code) {
      return parse(code).map(other -> other.normalized().equals(gtin.normalized())).orElse(false);
    }
  }

  /** Starts looking up a code; returns null for no code or one that is not a valid GTIN. */
  public Pending start(String code, CodeSource source) {
    Optional<Gtin> gtin = parse(code);
    if (gtin.isEmpty()) {
      return null;
    }
    CompletableFuture<Optional<SkuView>> answer =
        CompletableFuture.supplyAsync(
            () -> Optional.ofNullable(lookups.lookup(gtin.get().value()).sku()), executor);
    return new Pending(gtin.get(), source, System.nanoTime(), answer);
  }

  /**
   * The product the lookup found, waiting no longer than the timeout counted from its start. Asked
   * again, it answers the same without waiting.
   */
  public Optional<CatalogProduct> await(Pending pending) {
    if (pending.awaited == null) {
      pending.awaited = waitFor(pending);
    }
    return pending.awaited;
  }

  private Optional<CatalogProduct> waitFor(Pending pending) {
    long remaining = timeout.toNanos() - (System.nanoTime() - pending.startedAt);
    try {
      Optional<SkuView> sku = pending.answer.get(Math.max(0, remaining), TimeUnit.NANOSECONDS);
      count(sku.isPresent() ? "found" : "not_found");
      return sku.map(found -> new CatalogProduct(pending.gtin.value(), pending.source, found));
    } catch (TimeoutException late) {
      count("timeout");
    } catch (ExecutionException failure) {
      count("failed");
      log.warn("Label product lookup failed: {}", failure.getCause().toString());
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
    }
    return Optional.empty();
  }

  @Override
  public void destroy() {
    executor.shutdownNow();
  }

  private void count(String outcome) {
    meters.counter("capture.catalog.lookups", "outcome", outcome).increment();
  }

  private static Optional<Gtin> parse(String code) {
    if (code == null) {
      return Optional.empty();
    }
    try {
      return Optional.of(Gtin.parse(code));
    } catch (IllegalArgumentException notAGtin) {
      return Optional.empty();
    }
  }
}
