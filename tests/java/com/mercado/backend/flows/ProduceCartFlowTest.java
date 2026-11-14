package com.mercado.backend.flows;

import static org.assertj.core.api.Assertions.assertThat;

import com.mercado.backend.support.FakeCatalogTestSupport;
import com.mercado.backend.support.FakeProductCatalogProvider;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** Produce picked from the reference list: cart lines named after it and its category kept. */
class ProduceCartFlowTest extends FakeCatalogTestSupport {
  @Test
  void aProduceItemNamesTheLineWhenNoNameIsSent() {
    TestUser user = registerUser();
    String items = itemsPath(startSession(user, null));

    Json cart = post(items, produce("tomate-italiano", null), user);

    assertThat(cart.status()).isEqualTo(HttpStatus.CREATED);
    assertThat(cart.string("items.0.name")).isEqualTo("Tomate italiano");
    assertThat(cart.at("items.0.produce"))
        .isEqualTo(
            Map.of("slug", "tomate-italiano", "name", "Tomate italiano", "species", "tomate"));
    assertThat(cart.string("items.0.entryMethod")).isEqualTo("PRODUCE_LIST");
    assertThat(cart.string("items.0.lineTotal")).isEqualTo("8.99");
  }

  @Test
  void aNameSentByTheClientIsKept() {
    TestUser user = registerUser();
    String items = itemsPath(startSession(user, null));

    Json cart = post(items, produce("tomate", "Tomate da feira"), user);

    assertThat(cart.string("items.0.name")).isEqualTo("Tomate da feira");
    assertThat(cart.string("items.0.produce.slug")).isEqualTo("tomate");
  }

  @Test
  void rejectsUnknownItemsAndProduceTogetherWithACatalogProduct() {
    TestUser user = registerUser();
    String items = itemsPath(startSession(user, null));
    Map<String, Object> withBarcode = produce("tomate", null);
    withBarcode.put(
        "barcode",
        externalProduct(FakeProductCatalogProvider.FOOD, "Molho", "Marca", "340", "G", null));

    Json unknown = post(items, produce("tomate-azul", null), user);
    Json both = post(items, withBarcode, user);

    assertThat(unknown.status()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(unknown.code()).isEqualTo("UNKNOWN_PRODUCE_ITEM");
    assertThat(both.status()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(both.code()).isEqualTo("INVALID_CART_ITEM");
  }

  @Test
  void aManualLineCanBeNamedAfterAProduceItemButACatalogLineCannot() {
    TestUser user = registerUser();
    String items = itemsPath(startSession(user, null));
    String barcode =
        externalProduct(FakeProductCatalogProvider.FOOD, "Molho", "Marca", "340", "G", null);
    String skuId = get("/api/catalog/lookup?barcode=" + barcode, user).string("sku.id");
    String manual = post(items, item("Mandioca?", "1", "KG", "6.00"), user).string("items.0.id");
    String catalog =
        post(
                items,
                Map.of("skuId", skuId, "quantity", "1", "unit", "PACKAGE", "priceAmount", "4.00"),
                user)
            .string("items.1.id");

    Json renamed = patch(items + "/" + manual, Map.of("produceSlug", "mandioca"), user);
    Json refused = patch(items + "/" + catalog, Map.of("produceSlug", "mandioca"), user);

    assertThat(renamed.string("items.0.name")).isEqualTo("Mandioca");
    assertThat(renamed.string("items.0.produce.slug")).isEqualTo("mandioca");
    assertThat(refused.code()).isEqualTo("INVALID_CART_ITEM");
  }

  @Test
  void theCompletedPurchaseKeepsTheProduceCategory() {
    TestUser user = registerUser();
    String sessionId = startSession(user, null);
    post(itemsPath(sessionId), produce("banana-prata", null), user);

    Json purchase = post("/api/shopping-sessions/" + sessionId + "/complete", null, user);

    assertThat(purchase.status()).isEqualTo(HttpStatus.CREATED);
    assertThat(purchase.string("lines.0.name")).isEqualTo("Banana prata");
    assertThat(purchase.string("lines.0.categoryPath")).isEqualTo("Produce > Fruits");
  }

  @Test
  void requiresAuthentication() {
    TestUser user = registerUser();
    String items = itemsPath(startSession(user, null));

    assertThat(post(items, produce("tomate", null), null).status())
        .isEqualTo(HttpStatus.UNAUTHORIZED);
  }

  private static String itemsPath(String sessionId) {
    return "/api/shopping-sessions/" + sessionId + "/cart-items";
  }

  private static Map<String, Object> produce(String slug, String name) {
    Map<String, Object> body = new HashMap<>();
    body.put("produceSlug", slug);
    if (name != null) {
      body.put("name", name);
    }
    body.put("quantity", "1.2");
    body.put("unit", "KG");
    body.put("priceAmount", "7.49");
    body.put("entryMethod", "PRODUCE_LIST");
    return body;
  }
}
