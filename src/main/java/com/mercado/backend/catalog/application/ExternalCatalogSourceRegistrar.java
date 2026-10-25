package com.mercado.backend.catalog.application;

import com.mercado.backend.catalog.application.port.ExternalCatalogSourceInfo;
import com.mercado.backend.catalog.application.port.ProductCatalogProvider;
import com.mercado.backend.catalog.model.ExternalCatalogSource;
import com.mercado.backend.catalog.repository.ExternalCatalogSourceRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Registers the active provider's sources at startup. Rows of earlier providers are kept, so SKUs
 * they supplied keep their attribution after the adapter is replaced.
 */
@Component
@RequiredArgsConstructor
public class ExternalCatalogSourceRegistrar {
  private final ProductCatalogProvider provider;
  private final ExternalCatalogSourceRepository sources;
  private final Clock clock;

  @EventListener(ApplicationReadyEvent.class)
  @Transactional
  public void registerProviderSources() {
    register(provider.sources());
  }

  /** Creates or updates the given sources; also used by bulk imports. */
  @Transactional
  public void register(List<ExternalCatalogSourceInfo> infos) {
    Instant now = Instant.now(clock);
    for (ExternalCatalogSourceInfo info : infos) {
      sources
          .findById(info.code())
          .ifPresentOrElse(
              source ->
                  source.update(
                      info.displayName(),
                      info.licenseName(),
                      info.licenseUrl(),
                      info.attributionUrl(),
                      now),
              () ->
                  sources.save(
                      ExternalCatalogSource.register(
                          info.code(),
                          info.displayName(),
                          info.licenseName(),
                          info.licenseUrl(),
                          info.attributionUrl(),
                          now)));
    }
  }
}
