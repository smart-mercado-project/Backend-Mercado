package com.mercado.backend.flows;

import static org.assertj.core.api.Assertions.assertThat;

import com.mercado.backend.catalog.repository.ProductRepository;
import com.mercado.backend.catalog.repository.SkuRepository;
import com.mercado.backend.pricing.repository.PriceObservationRepository;
import com.mercado.backend.support.FakeCatalogTestSupport;
import com.mercado.backend.support.FakeProductCatalogProvider;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionTemplate;

/** Container-2 (review and complete), Container-6 (completed), and Container-4 (history). */
class PurchaseFlowTest extends FakeCatalogTestSupport {
  @Autowired PriceObservationRepository priceObservations;
  @Autowired SkuRepository skus;
  @Autowired ProductRepository products;
  @Autowired TransactionTemplate transactions;

  @Test
  void completingRecordsAnImmutablePurchaseOnce() {
    TestUser user = registerUser();
    String barcode =
        externalProduct(
            FakeProductCatalogProvider.FOOD,
            "Café Pilão",
            "Pilão",
            "500",
            "G",
            "pantry-coffee-and-tea");
    String skuId = get("/api/catalog/lookup?barcode=" + barcode, user).string("sku.id");
    String sessionId = startSession(user, "200.50");
    String items = "/api/shopping-sessions/" + sessionId + "/cart-items";
    post(
        items,
        Map.of("skuId", skuId, "quantity", "4", "unit", "PACKAGE", "priceAmount", "13.90"),
        user);
    Json cart =
        post(items, packaged("Café torrado e moído", "Melitta", "500", "G", "4", "13.90"), user);

    Json completed = post("/api/shopping-sessions/" + sessionId + "/complete", null, user);

    assertThat(completed.status()).isEqualTo(HttpStatus.CREATED);
    assertThat(completed.string("totalAmount"))
        .isEqualTo(cart.string("summary.totalAmount"))
        .isEqualTo("111.20");
    assertThat(completed.string("budgetAmount")).isEqualTo("200.50");
    assertThat(completed.string("remainingAmount")).isEqualTo("89.30");
    assertThat(completed.at("lineCount")).isEqualTo(2);
    assertThat(completed.string("sessionId")).isEqualTo(sessionId);
    Map<?, ?> catalogLine =
        completed.list("lines").stream()
            .map(Map.class::cast)
            .filter(line -> skuId.equals(line.get("skuId")))
            .findFirst()
            .orElseThrow();
    assertThat(catalogLine.get("categoryPath")).isEqualTo("Pantry > Coffee & Tea");
    assertThat(catalogLine.get("lineTotal")).isEqualTo("55.60");

    Json again = post("/api/shopping-sessions/" + sessionId + "/complete", null, user);
    assertThat(again.status()).as("idempotent").isEqualTo(HttpStatus.OK);
    assertThat(again.string("id")).isEqualTo(completed.string("id"));
    assertThat(again.string("completedAt"))
        .as("timestamps keep the stored precision")
        .isEqualTo(completed.string("completedAt"));

    assertThat(get("/api/shopping-sessions/" + sessionId, user).string("status"))
        .isEqualTo("COMPLETED");
    assertThat(post(items, item("Pão", "1", "UNIT", "1.00"), user).code())
        .isEqualTo("SHOPPING_SESSION_NOT_ACTIVE");
    assertThat(post("/api/shopping-sessions/" + sessionId + "/cancel", null, user).status())
        .isEqualTo(HttpStatus.CONFLICT);
    startSession(user, null);

    UUID userId =
        priceObservations.findAll().stream()
            .filter(observation -> observation.getSkuId().toString().equals(skuId))
            .findFirst()
            .orElseThrow()
            .getCreatedByUserId();
    assertThat(priceObservations.findByCreatedByUserIdOrderByObservedAtDesc(userId))
        .as("only the catalog line records a private price observation")
        .singleElement()
        .satisfies(
            observation -> assertThat(observation.getAmount()).isEqualByComparingTo("13.90"));
  }

  @Test
  void catalogChangesDoNotRewriteHistory() {
    TestUser user = registerUser();
    String barcode =
        externalProduct(FakeProductCatalogProvider.FOOD, "Nome Original", "Marca", "1", "KG", null);
    String skuId = get("/api/catalog/lookup?barcode=" + barcode, user).string("sku.id");
    String sessionId = startSession(user, null);
    post(
        "/api/shopping-sessions/" + sessionId + "/cart-items",
        Map.of("skuId", skuId, "quantity", "1", "unit", "PACKAGE", "priceAmount", "9.00"),
        user);
    String purchaseId =
        post("/api/shopping-sessions/" + sessionId + "/complete", null, user).string("id");

    transactions.executeWithoutResult(
        status -> {
          var sku = skus.findById(UUID.fromString(skuId)).orElseThrow();
          products
              .findById(sku.getProductId())
              .orElseThrow()
              .describe("Nome Novo", "Outra", null, Instant.now());
        });

    assertThat(get("/api/purchases/" + purchaseId, user).string("lines.0.name"))
        .isEqualTo("Nome Original");
    assertThat(get("/api/catalog/lookup?barcode=" + barcode, user).string("sku.name"))
        .isEqualTo("Nome Novo");
  }

  @Test
  void cannotCompleteAnEmptyOrCancelledSession() {
    TestUser user = registerUser();
    String empty = startSession(user, null);
    assertThat(post("/api/shopping-sessions/" + empty + "/complete", null, user).code())
        .isEqualTo("EMPTY_CART");

    String items = "/api/shopping-sessions/" + empty + "/cart-items";
    String itemId = post(items, item("Leite", "1", "UNIT", "5.00"), user).string("items.0.id");
    delete(items + "/" + itemId, user);
    assertThat(post("/api/shopping-sessions/" + empty + "/complete", null, user).code())
        .as("removed lines do not count")
        .isEqualTo("EMPTY_CART");

    post("/api/shopping-sessions/" + empty + "/cancel", null, user);
    assertThat(post("/api/shopping-sessions/" + empty + "/complete", null, user).code())
        .isEqualTo("SHOPPING_SESSION_NOT_ACTIVE");
    assertThat(post("/api/shopping-sessions/" + empty + "/complete", null, registerUser()).status())
        .isEqualTo(HttpStatus.NOT_FOUND);
  }

  @Test
  void deactivatedCatalogLineCannotCreateAnotherPurchaseOrPriceObservation() {
    TestUser user = registerUser();
    String barcode =
        externalProduct(FakeProductCatalogProvider.FOOD, "Leite", "Marca", "1", "L", null);
    String skuId = get("/api/catalog/lookup?barcode=" + barcode, user).string("sku.id");
    String sessionId = startSession(user, null);
    String items = "/api/shopping-sessions/" + sessionId + "/cart-items";
    String itemId =
        post(
                items,
                Map.of("skuId", skuId, "quantity", "1", "unit", "PACKAGE", "priceAmount", "5.00"),
                user)
            .string("items.0.id");
    transactions.executeWithoutResult(
        status -> skus.findById(UUID.fromString(skuId)).orElseThrow().deactivate(Instant.now()));

    assertThat(post("/api/shopping-sessions/" + sessionId + "/complete", null, user).code())
        .isEqualTo("CATALOG_ITEM_UNAVAILABLE");
    assertThat(
            priceObservations.findAll().stream()
                .noneMatch(o -> o.getSkuId().toString().equals(skuId)))
        .isTrue();
    delete(items + "/" + itemId, user);
    post(items, item("Leite", "1", "UNIT", "5.00"), user);
    assertThat(post("/api/shopping-sessions/" + sessionId + "/complete", null, user).status())
        .isEqualTo(HttpStatus.CREATED);
  }

  @Test
  void purchaseHistoryIsPrivateAndPaged() {
    TestUser user = registerUser();
    for (String price : List.of("10.00", "20.00", "30.00")) {
      String sessionId = startSession(user, null);
      post(
          "/api/shopping-sessions/" + sessionId + "/cart-items",
          item("Item", "1", "UNIT", price),
          user);
      post("/api/shopping-sessions/" + sessionId + "/complete", null, user);
    }

    Json firstPage = get("/api/purchases?page=0&size=2", user);
    assertThat(firstPage.at("total")).isEqualTo(3);
    assertThat(firstPage.list("items")).hasSize(2);
    assertThat(firstPage.string("items.0.totalAmount")).as("most recent first").isEqualTo("30.00");
    assertThat(firstPage.at("items.0.lineCount")).isEqualTo(1);
    assertThat(firstPage.map("items.0")).doesNotContainKey("lines");
    assertThat(get("/api/purchases?page=1&size=2", user).list("items")).hasSize(1);

    String purchaseId = firstPage.string("items.0.id");
    assertThat(get("/api/purchases/" + purchaseId, registerUser()).code())
        .isEqualTo("PURCHASE_NOT_FOUND");
    assertThat(get("/api/purchases", registerUser()).at("total")).isEqualTo(0);
  }

  @Test
  void itemHistoryReturnsLastPricesByRecencyOrFrequency() {
    TestUser user = registerUser();
    String barcode =
        externalProduct(FakeProductCatalogProvider.FOOD, "Café Pilão", "Pilão", "500", "G", null);
    String skuId = get("/api/catalog/lookup?barcode=" + barcode, user).string("sku.id");

    buy(
        user,
        Map.of("skuId", skuId, "quantity", "1", "unit", "PACKAGE", "priceAmount", "13.90"),
        item("Leite Integral", "2", "L", "4.99"));
    buy(user, Map.of("skuId", skuId, "quantity", "2", "unit", "PACKAGE", "priceAmount", "14.50"));
    buy(user, packaged("Açúcar Cristal", "União", "1", "KG", "1", "5.49"));

    Json recent = get("/api/me/item-history", user);
    assertThat(recent.list("items")).hasSize(3);
    assertThat(recent.string("items.0.name")).isEqualTo("Açúcar Cristal");
    assertThat(recent.at("items.0.packageContent"))
        .isEqualTo(Map.of("quantity", "1", "unit", "KG"));

    Json frequent = get("/api/me/item-history?sort=frequent", user);
    assertThat(frequent.string("items.0.skuId")).isEqualTo(skuId);
    assertThat(frequent.at("items.0.timesPurchased")).isEqualTo(2);
    assertThat(frequent.string("items.0.lastPrice.amount"))
        .as("latest price wins")
        .isEqualTo("14.50");
    assertThat(frequent.string("items.0.lastPrice.unit")).isEqualTo("PACKAGE");

    assertThat(get("/api/me/item-history?q=acucar", user).string("items.0.name"))
        .isEqualTo("Açúcar Cristal");
    assertThat(
            get("/api/me/item-history?q=" + barcode.substring(0, 10), user).string("items.0.skuId"))
        .isEqualTo(skuId);
    assertThat(get("/api/me/item-history?sort=cheapest", user).code()).isEqualTo("INVALID_SORT");
    assertThat(get("/api/me/item-history", registerUser()).list("items")).isEmpty();
  }

  @SafeVarargs
  private void buy(TestUser user, Map<String, Object>... lines) {
    String sessionId = startSession(user, null);
    for (Map<String, Object> line : lines) {
      assertThat(post("/api/shopping-sessions/" + sessionId + "/cart-items", line, user).status())
          .isEqualTo(HttpStatus.CREATED);
    }
    assertThat(post("/api/shopping-sessions/" + sessionId + "/complete", null, user).status())
        .isEqualTo(HttpStatus.CREATED);
  }

  @Test
  void aConfirmedShelfLabelPriceBecomesAnOcrConfirmedObservation() {
    TestUser user = registerUser();
    String labelled = lookUp(user, "Café Pilão Rótulo");
    String typed = lookUp(user, "Café Pilão Digitado");
    String sessionId = startSession(user, null);
    String items = "/api/shopping-sessions/" + sessionId + "/cart-items";
    post(
        items,
        Map.of(
            "skuId", labelled,
            "quantity", "1",
            "unit", "PACKAGE",
            "priceAmount", "13.90",
            "entryMethod", "BARCODE",
            "priceSource", "SHELF_LABEL"),
        user);
    post(
        items,
        Map.of("skuId", typed, "quantity", "1", "unit", "PACKAGE", "priceAmount", "14.90"),
        user);
    Map<String, Object> manual = item("Biscoito da feira", "1", "PACKAGE", "4.79");
    manual.put("priceSource", "SHELF_LABEL");
    post(items, manual, user);

    assertThat(post("/api/shopping-sessions/" + sessionId + "/complete", null, user).status())
        .isEqualTo(HttpStatus.CREATED);

    assertThat(get("/api/price-observations?skuId=" + labelled, user).string("items.0.source"))
        .isEqualTo("OCR_CONFIRMED");
    assertThat(get("/api/price-observations?skuId=" + typed, user).string("items.0.source"))
        .isEqualTo("USER_INPUT");
    assertThat(get("/api/price-observations", user).list("items"))
        .as("a line without a SKU records no observation")
        .hasSize(2);
  }

  private String lookUp(TestUser user, String name) {
    String barcode =
        externalProduct(
            FakeProductCatalogProvider.FOOD, name, "Pilão", "500", "G", "pantry-coffee-and-tea");
    return get("/api/catalog/lookup?barcode=" + barcode, user).string("sku.id");
  }
}
