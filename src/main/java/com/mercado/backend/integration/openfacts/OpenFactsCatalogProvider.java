package com.mercado.backend.integration.openfacts;

import com.mercado.backend.catalog.application.port.ExternalCatalogSourceInfo;
import com.mercado.backend.catalog.application.port.ExternalProduct;
import com.mercado.backend.catalog.application.port.LookupOutcome;
import com.mercado.backend.catalog.application.port.ProductCatalogProvider;
import com.mercado.backend.catalog.model.Gtin;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Catalog provider backed by the Open Facts databases. It asks each configured database in order
 * and stops at the first match, reporting which databases had no match or failed.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.catalog.provider", havingValue = "open-facts")
public class OpenFactsCatalogProvider implements ProductCatalogProvider {
  static final String LICENSE_NAME = "ODbL 1.0";
  static final String LICENSE_URL = "https://opendatacommons.org/licenses/odbl/1-0/";

  private final OpenFactsProperties properties;
  private final OpenFactsClient client;
  private final OpenFactsProductMapper mapper;

  public OpenFactsCatalogProvider(OpenFactsProperties properties, JsonMapper json) {
    this.properties = properties;
    this.client = new OpenFactsClient(properties, RestClient.builder(), json);
    this.mapper = new OpenFactsProductMapper(OpenFactsCategoryMap.load(), json);
  }

  @Override
  public LookupOutcome findByGtin(Gtin gtin) {
    List<String> withoutMatch = new ArrayList<>();
    List<String> failed = new ArrayList<>();
    for (OpenFactsProperties.Database database : properties.databases()) {
      Optional<JsonNode> product;
      try {
        product = client.fetchProduct(database, gtin.value());
      } catch (OpenFactsUnavailableException exception) {
        log.warn(
            "Open Facts lookup failed for {} in {}: {}",
            gtin,
            database.code(),
            exception.getMessage());
        failed.add(database.code());
        continue;
      }
      Optional<ExternalProduct> mapped =
          product.flatMap(node -> mapper.map(database.code(), gtin, node));
      if (mapped.isPresent()) {
        return new LookupOutcome(mapped, withoutMatch, failed);
      }
      withoutMatch.add(database.code());
    }
    return new LookupOutcome(Optional.empty(), withoutMatch, failed);
  }

  @Override
  public List<ExternalCatalogSourceInfo> sources() {
    return sources(properties);
  }

  static List<ExternalCatalogSourceInfo> sources(OpenFactsProperties properties) {
    return properties.databases().stream()
        .map(
            database ->
                new ExternalCatalogSourceInfo(
                    database.code(),
                    database.displayName(),
                    LICENSE_NAME,
                    LICENSE_URL,
                    database.baseUrl()))
        .toList();
  }
}
