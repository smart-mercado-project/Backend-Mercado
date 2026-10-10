package com.mercado.backend.catalog.application;

import com.mercado.backend.catalog.application.port.ExternalCatalogSourceInfo;
import com.mercado.backend.catalog.application.port.LookupOutcome;
import com.mercado.backend.catalog.application.port.ProductCatalogProvider;
import com.mercado.backend.catalog.model.ExternalCatalogLookup;
import com.mercado.backend.catalog.model.Gtin;
import com.mercado.backend.catalog.repository.ExternalCatalogLookupRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * Barcode lookup: the local catalog first, then cached negative answers, then the external
 * provider. Provider trouble never fails the request; the shopper falls back to manual entry.
 *
 * <p>Not transactional on purpose: the provider call happens outside any database transaction.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CatalogLookupService {
  private final CatalogQueryService catalog;
  private final ProductCatalogProvider provider;
  private final ExternalCatalogLookupRepository lookups;
  private final ExternalProductIngestionService ingestion;
  private final CatalogLookupProperties properties;
  private final Clock clock;

  public CatalogLookupResult lookup(String barcode) {
    Gtin gtin = InvalidGtinException.parse(barcode);
    Optional<SkuView> local = catalog.findActiveSkuByGtin(gtin);
    if (local.isPresent()) {
      return CatalogLookupResult.found(gtin, local.get());
    }

    List<String> sourceCodes =
        provider.sources().stream().map(ExternalCatalogSourceInfo::code).toList();
    if (sourceCodes.isEmpty() || allSourcesSuppressed(gtin, sourceCodes)) {
      return CatalogLookupResult.notFound(gtin);
    }

    LookupOutcome outcome = askProvider(gtin, sourceCodes);
    Optional<UUID> skuId;
    try {
      skuId = ingestion.recordOutcome(gtin, outcome);
    } catch (DataIntegrityViolationException concurrentWrite) {
      skuId = ingestion.recordOutcome(gtin, outcome);
    }
    return skuId
        .flatMap(catalog::findActiveSku)
        .map(sku -> CatalogLookupResult.found(gtin, sku))
        .orElseGet(() -> CatalogLookupResult.notFound(gtin));
  }

  private boolean allSourcesSuppressed(Gtin gtin, List<String> sourceCodes) {
    Instant now = Instant.now(clock);
    Map<String, ExternalCatalogLookup> known =
        lookups.findByNormalizedGtin(gtin.normalized()).stream()
            .collect(Collectors.toMap(ExternalCatalogLookup::getSourceCode, Function.identity()));
    return sourceCodes.stream()
        .allMatch(
            code ->
                known.containsKey(code)
                    && known
                        .get(code)
                        .suppressesRequestAt(
                            now, properties.negativeTtl(), properties.errorRetryAfter()));
  }

  private LookupOutcome askProvider(Gtin gtin, List<String> sourceCodes) {
    try {
      return provider.findByGtin(gtin);
    } catch (RuntimeException exception) {
      log.warn("External catalog lookup failed for {}: {}", gtin, exception.toString());
      return LookupOutcome.failed(sourceCodes);
    }
  }

  public record CatalogLookupResult(boolean found, String barcode, SkuView sku) {
    static CatalogLookupResult found(Gtin gtin, SkuView sku) {
      return new CatalogLookupResult(true, gtin.value(), sku);
    }

    static CatalogLookupResult notFound(Gtin gtin) {
      return new CatalogLookupResult(false, gtin.value(), null);
    }
  }
}
