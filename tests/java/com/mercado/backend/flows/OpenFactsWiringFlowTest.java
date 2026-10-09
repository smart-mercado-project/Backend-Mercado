package com.mercado.backend.flows;

import static org.assertj.core.api.Assertions.assertThat;

import com.mercado.backend.support.IntegrationTestSupport;
import com.mercado.backend.support.TestGtins;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestPropertySource;

/**
 * Boots the application with the real Open Facts adapter. Every database points to a closed local
 * port, so a lookup exercises the adapter's failure path without leaving the machine. A list
 * property set here replaces the whole configured list, so each database is declared in full.
 */
@TestPropertySource(
    properties = {
      "app.catalog.provider=open-facts",
      "app.catalog.open-facts.timeout=500ms",
      "app.catalog.open-facts.databases[0].code=open-food-facts",
      "app.catalog.open-facts.databases[0].display-name=Open Food Facts",
      "app.catalog.open-facts.databases[0].base-url=http://127.0.0.1:9",
      "app.catalog.open-facts.databases[1].code=open-beauty-facts",
      "app.catalog.open-facts.databases[1].display-name=Open Beauty Facts",
      "app.catalog.open-facts.databases[1].base-url=http://127.0.0.1:9"
    })
class OpenFactsWiringFlowTest extends IntegrationTestSupport {
  @Test
  void unreachableOpenFactsNeverBreaksTheScanner() {
    TestUser user = registerUser();
    String barcode = TestGtins.next();

    Json lookup = get("/api/catalog/lookup?barcode=" + barcode, user);

    assertThat(lookup.status()).isEqualTo(HttpStatus.OK);
    assertThat(lookup.body()).isEqualTo(Map.of("found", false, "barcode", barcode));
  }
}
