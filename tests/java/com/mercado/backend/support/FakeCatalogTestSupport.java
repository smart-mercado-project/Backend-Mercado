package com.mercado.backend.support;

import com.mercado.backend.catalog.application.port.ExternalProduct;
import com.mercado.backend.catalog.model.Gtin;
import java.math.BigDecimal;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

/**
 * Integration tests whose external catalog is the programmable {@link FakeProductCatalogProvider}.
 */
@Import(FakeCatalogTestSupport.FakeCatalogConfig.class)
@TestPropertySource(properties = "app.catalog.provider=fake")
public abstract class FakeCatalogTestSupport extends IntegrationTestSupport {
  @Autowired protected FakeProductCatalogProvider catalog;

  /** Registers a product in the fake external catalog and returns its barcode. */
  protected String externalProduct(
      String source, String name, String brand, String quantity, String unit, String categorySlug) {
    String barcode = TestGtins.next();
    catalog.givenProduct(
        new ExternalProduct(
            Gtin.parse(barcode),
            source,
            name,
            brand,
            null,
            quantity == null ? null : new BigDecimal(quantity),
            unit,
            categorySlug,
            "https://images.example/" + barcode + ".jpg",
            Instant.parse("2026-01-01T00:00:00Z"),
            "{\"code\":\"" + barcode + "\"}"));
    return barcode;
  }

  @TestConfiguration
  static class FakeCatalogConfig {
    @Bean
    FakeProductCatalogProvider fakeProductCatalogProvider() {
      return new FakeProductCatalogProvider();
    }
  }
}
