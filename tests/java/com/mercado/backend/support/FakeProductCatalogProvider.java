package com.mercado.backend.support;

import com.mercado.backend.catalog.application.port.ExternalCatalogSourceInfo;
import com.mercado.backend.catalog.application.port.ExternalProduct;
import com.mercado.backend.catalog.application.port.LookupOutcome;
import com.mercado.backend.catalog.application.port.ProductCatalogProvider;
import com.mercado.backend.catalog.model.Gtin;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** A programmable external catalog with two sources, used through the real catalog port. */
public class FakeProductCatalogProvider implements ProductCatalogProvider {
  public static final String FOOD = "fake-food";
  public static final String BEAUTY = "fake-beauty";

  private final Map<String, ExternalProduct> products = new ConcurrentHashMap<>();
  private final Set<String> failing = ConcurrentHashMap.newKeySet();
  private final Map<String, AtomicInteger> calls = new ConcurrentHashMap<>();
  private final Map<String, Duration> delays = new ConcurrentHashMap<>();

  public void givenProduct(ExternalProduct product) {
    products.put(product.gtin().normalized(), product);
  }

  /** Makes the lookup of a barcode take at least this long. */
  public void givenDelay(String barcode, Duration delay) {
    delays.put(Gtin.parse(barcode).normalized(), delay);
  }

  public void givenFailure(String barcode) {
    failing.add(Gtin.parse(barcode).normalized());
  }

  public void clearFailure(String barcode) {
    failing.remove(Gtin.parse(barcode).normalized());
  }

  public int calls(String barcode) {
    return calls.getOrDefault(Gtin.parse(barcode).normalized(), new AtomicInteger()).get();
  }

  @Override
  public LookupOutcome findByGtin(Gtin gtin) {
    calls.computeIfAbsent(gtin.normalized(), key -> new AtomicInteger()).incrementAndGet();
    Duration delay = delays.get(gtin.normalized());
    if (delay != null) {
      try {
        Thread.sleep(delay);
      } catch (InterruptedException interrupted) {
        Thread.currentThread().interrupt();
      }
    }
    if (failing.contains(gtin.normalized())) {
      return LookupOutcome.failed(List.of(FOOD, BEAUTY));
    }
    ExternalProduct product = products.get(gtin.normalized());
    if (product == null) {
      return new LookupOutcome(Optional.empty(), List.of(FOOD, BEAUTY), List.of());
    }
    List<String> earlier = product.sourceCode().equals(BEAUTY) ? List.of(FOOD) : List.of();
    return new LookupOutcome(Optional.of(product), earlier, List.of());
  }

  @Override
  public List<ExternalCatalogSourceInfo> sources() {
    return List.of(
        new ExternalCatalogSourceInfo(
            FOOD, "Fake Food Facts", "ODbL 1.0", "https://license", "https://food"),
        new ExternalCatalogSourceInfo(
            BEAUTY, "Fake Beauty Facts", "ODbL 1.0", "https://license", "https://beauty"));
  }
}
