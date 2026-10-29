package com.mercado.backend.flows;

import static org.assertj.core.api.Assertions.assertThat;

import com.mercado.backend.support.IntegrationTestSupport;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** How each cart line's identity and price were entered: entryMethod and priceSource. */
class CartItemOriginFlowTest extends IntegrationTestSupport {
  @Test
  void linesDefaultToManualEntry() {
    TestUser user = registerUser();
    String items = itemsPath(startSession(user, null));

    Json cart = post(items, item("Tomate", "1.2", "KG", "7.50"), user);

    assertThat(cart.status()).isEqualTo(HttpStatus.CREATED);
    assertThat(cart.string("items.0.entryMethod")).isEqualTo("MANUAL");
    assertThat(cart.string("items.0.priceSource")).isEqualTo("MANUAL");
  }

  @Test
  void recordsTheOriginSentByTheClientAndShowsItInEverySessionRead() {
    TestUser user = registerUser();
    String items = itemsPath(startSession(user, null));

    post(items, labelled(item("Biscoito", "1", "PACKAGE", "4.79"), "SHELF_LABEL"), user);
    Map<String, Object> barcode = item("Leite", "2", "PACKAGE", "5.49");
    barcode.put("entryMethod", "BARCODE");
    post(items, barcode, user);

    Json active = get("/api/shopping-sessions/active", user);
    assertThat(active.string("items.0.entryMethod")).isEqualTo("SHELF_LABEL");
    assertThat(active.string("items.0.priceSource")).isEqualTo("SHELF_LABEL");
    assertThat(active.string("items.1.entryMethod")).isEqualTo("BARCODE");
    assertThat(active.string("items.1.priceSource")).isEqualTo("MANUAL");
  }

  @Test
  void rejectsUnknownOriginValues() {
    TestUser user = registerUser();
    String items = itemsPath(startSession(user, null));

    Map<String, Object> badEntry = item("Tomate", "1", "KG", "7.50");
    badEntry.put("entryMethod", "CAMERA");
    Map<String, Object> badPrice = item("Tomate", "1", "KG", "7.50");
    badPrice.put("priceSource", "OCR");

    assertThat(post(items, badEntry, user).code()).isEqualTo("VALIDATION_FAILED");
    assertThat(post(items, badPrice, user).code()).isEqualTo("VALIDATION_FAILED");
  }

  @Test
  void aChangedPriceWithoutASourceBecomesAShopperCorrection() {
    TestUser user = registerUser();
    String items = itemsPath(startSession(user, null));
    String id =
        post(items, labelled(item("Biscoito", "1", "PACKAGE", "4.79"), "SHELF_LABEL"), user)
            .string("items.0.id");
    String line = items + "/" + id;

    Json quantityOnly = patch(line, Map.of("quantity", "2"), user);
    assertThat(quantityOnly.string("items.0.priceSource")).isEqualTo("SHELF_LABEL");

    Json samePrice = patch(line, Map.of("priceAmount", "4.79"), user);
    assertThat(samePrice.string("items.0.priceSource")).isEqualTo("SHELF_LABEL");

    Json corrected = patch(line, Map.of("priceAmount", "4.99"), user);
    assertThat(corrected.string("items.0.priceSource")).isEqualTo("MANUAL");

    Json reread = patch(line, Map.of("priceAmount", "4.89", "priceSource", "SHELF_LABEL"), user);
    assertThat(reread.string("items.0.priceSource")).isEqualTo("SHELF_LABEL");
    assertThat(reread.string("items.0.priceAmount")).isEqualTo("4.89");

    Json declared = patch(line, Map.of("priceSource", "MANUAL"), user);
    assertThat(declared.string("items.0.priceSource")).isEqualTo("MANUAL");
  }

  @Test
  void anUpdateNeverChangesTheEntryMethod() {
    TestUser user = registerUser();
    String items = itemsPath(startSession(user, null));
    String id =
        post(items, labelled(item("Biscoito", "1", "PACKAGE", "4.79"), "SHELF_LABEL"), user)
            .string("items.0.id");

    Json updated = patch(items + "/" + id, Map.of("quantity", "3", "entryMethod", "BARCODE"), user);

    assertThat(updated.status()).isEqualTo(HttpStatus.OK);
    assertThat(updated.string("items.0.entryMethod")).isEqualTo("SHELF_LABEL");
  }

  @Test
  void aReplacementCarriesItsOwnOriginAndTheSourceKeepsItsOwn() {
    TestUser user = registerUser();
    String items = itemsPath(startSession(user, null));
    String sourceId = post(items, item("Café", "1", "PACKAGE", "15.90"), user).string("items.0.id");

    Json substituted =
        post(
            items + "/" + sourceId + "/substitutions",
            Map.of(
                "replacement",
                labelled(item("Café da casa", "1", "PACKAGE", "12.90"), "SHELF_LABEL")),
            user);

    assertThat(substituted.status()).isEqualTo(HttpStatus.CREATED);
    assertThat(substituted.list("items")).hasSize(1);
    assertThat(substituted.string("items.0.name")).isEqualTo("Café da casa");
    assertThat(substituted.string("items.0.entryMethod")).isEqualTo("SHELF_LABEL");
    assertThat(substituted.string("items.0.priceSource")).isEqualTo("SHELF_LABEL");
  }

  private static String itemsPath(String sessionId) {
    return "/api/shopping-sessions/" + sessionId + "/cart-items";
  }

  private static Map<String, Object> labelled(Map<String, Object> body, String origin) {
    Map<String, Object> copy = new HashMap<>(body);
    copy.put("entryMethod", origin);
    copy.put("priceSource", origin);
    return copy;
  }
}
