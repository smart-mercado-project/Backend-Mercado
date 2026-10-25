package com.mercado.backend.integration.none;

import com.mercado.backend.catalog.application.port.ExternalCatalogSourceInfo;
import com.mercado.backend.catalog.application.port.LookupOutcome;
import com.mercado.backend.catalog.application.port.ProductCatalogProvider;
import com.mercado.backend.catalog.model.Gtin;
import java.util.List;
import java.util.Optional;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Used when no external catalog is configured: lookups use only the local catalog. */
@Component
@ConditionalOnProperty(name = "app.catalog.provider", havingValue = "none", matchIfMissing = true)
public class NoopProductCatalogProvider implements ProductCatalogProvider {
  @Override
  public LookupOutcome findByGtin(Gtin gtin) {
    return new LookupOutcome(Optional.empty(), List.of(), List.of());
  }

  @Override
  public List<ExternalCatalogSourceInfo> sources() {
    return List.of();
  }
}
