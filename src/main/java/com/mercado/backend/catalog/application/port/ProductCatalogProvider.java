package com.mercado.backend.catalog.application.port;

import com.mercado.backend.catalog.model.Gtin;
import java.util.List;

/**
 * The catalog core's only contract with external product catalogs. An adapter translates its
 * provider's data into Mercadô units and category slugs; the core never sees provider-specific
 * identifiers, taxonomies, or transport details.
 */
public interface ProductCatalogProvider {
  /**
   * Looks up a GTIN. Provider failures are reported per source in the outcome instead of thrown, so
   * the core can cache them and fall back to manual entry.
   */
  LookupOutcome findByGtin(Gtin gtin);

  /** Sources this provider may answer from, registered at startup for attribution. */
  List<ExternalCatalogSourceInfo> sources();
}
