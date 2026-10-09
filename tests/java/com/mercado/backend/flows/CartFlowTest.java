package com.mercado.backend.flows;

import static org.assertj.core.api.Assertions.assertThat;

import com.mercado.backend.support.IntegrationTestSupport;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** Container-1 (current purchase) and Container-3 (manual add): server-side totals. */
class CartFlowTest extends IntegrationTestSupport {
  @Test
  void reproducesTheCurrentPurchaseScreen() {
    TestUser user = registerUser();
    String id = startSession(user, "200.50");
    String items = "/api/shopping-sessions/" + id + "/cart-items";

    Map<String, Object> pilao = packaged("Café torrado e moído", "Pilão", "500", "G", "4", "13.90");
    pilao.put("variant", "Extraforte");
    Json first = post(items, pilao, user);
    Json second =
        post(items, packaged("Café torrado e moído", "Melitta", "500", "G", "4", "13.90"), user);

    assertThat(first.status()).isEqualTo(HttpStatus.CREATED);
    assertThat(second.at("summary"))
        .isEqualTo(
            Map.of(
                "itemCount",
                2,
                "totalAmount",
                "111.20",
                "remainingAmount",
                "89.30",
                "budgetUsedPercent",
                55,
                "overBudget",
                false));
    assertThat(second.at("items.0"))
        .satisfies(
            line -> {
              @SuppressWarnings("unchecked")
              Map<String, Object> item = (Map<String, Object>) line;
              assertThat(item.get("name")).isEqualTo("Café torrado e moído");
              assertThat(item.get("brand")).isEqualTo("Pilão");
              assertThat(item.get("variant")).isEqualTo("Extraforte");
              assertThat(item.get("packageContent"))
                  .isEqualTo(Map.of("quantity", "500", "unit", "G"));
              assertThat(item.get("quantity")).isEqualTo("4");
              assertThat(item.get("unit")).isEqualTo("PACKAGE");
              assertThat(item.get("priceAmount")).isEqualTo("13.90");
              assertThat(item.get("priceUnit")).isEqualTo("PACKAGE");
              assertThat(item.get("lineTotal")).isEqualTo("55.60");
              assertThat(item.get("comparablePrice"))
                  .isEqualTo(Map.of("amount", "27.80", "unit", "KG"));
              assertThat(item).doesNotContainKeys("skuId", "source", "contributedByShoppers");
            });
  }

  @Test
  void looseItemsAndPricesPerKilogram() {
    TestUser user = registerUser();
    String id = startSession(user, null);
    String items = "/api/shopping-sessions/" + id + "/cart-items";

    Json tomatoes = post(items, item("Tomate", "1.2", "KG", "7.50"), user);
    assertThat(tomatoes.string("items.0.lineTotal")).isEqualTo("9.00");

    Map<String, Object> cheese = item("Queijo minas", "500", "G", "27.80");
    cheese.put("priceUnit", "KG");
    Json withCheese = post(items, cheese, user);
    assertThat(withCheese.string("items.1.lineTotal")).isEqualTo("13.90");
    assertThat(withCheese.string("summary.totalAmount")).isEqualTo("22.90");
  }

  @Test
  void rejectsInconsistentItems() {
    TestUser user = registerUser();
    String items = "/api/shopping-sessions/" + startSession(user, null) + "/cart-items";

    Map<String, Object> massPerLitre = item("Leite", "1", "KG", "5.00");
    massPerLitre.put("priceUnit", "L");
    assertThat(post(items, massPerLitre, user).code()).isEqualTo("INCOMPATIBLE_UNITS");
    assertThat(post(items, item("Leite", "1", "GALLON", "5.00"), user).code())
        .isEqualTo("UNKNOWN_UNIT");
    assertThat(post(items, item(null, "1", "UNIT", "5.00"), user).code())
        .isEqualTo("INVALID_CART_ITEM");
    assertThat(post(items, item("Leite", "0", "UNIT", "5.00"), user).code())
        .isEqualTo("VALIDATION_FAILED");
    assertThat(post(items, item("Leite", "1", "UNIT", "5.001"), user).code())
        .isEqualTo("VALIDATION_FAILED");

    Map<String, Object> both = item("Leite", "1", "UNIT", "5.00");
    both.put("skuId", UUID.randomUUID().toString());
    both.put("barcode", "7891000100103");
    assertThat(post(items, both, user).code()).isEqualTo("INVALID_CART_ITEM");

    Map<String, Object> checklist = item("Leite", "1", "UNIT", "5.00");
    checklist.put("sessionListItemId", UUID.randomUUID().toString());
    assertThat(post(items, checklist, user).code()).isEqualTo("SHOPPING_LISTS_NOT_SUPPORTED");

    Map<String, Object> unknownSku = item(null, "1", "UNIT", "5.00");
    unknownSku.put("skuId", UUID.randomUUID().toString());
    assertThat(post(items, unknownSku, user).code()).isEqualTo("SKU_NOT_FOUND");
  }

  @Test
  void budgetNeverBlocksTheCart() {
    TestUser user = registerUser();
    String items = "/api/shopping-sessions/" + startSession(user, "50.00") + "/cart-items";

    Json over = post(items, packaged("Café", "Pilão", "500", "G", "4", "13.90"), user);

    assertThat(over.status()).isEqualTo(HttpStatus.CREATED);
    assertThat(over.string("summary.remainingAmount")).isEqualTo("-5.60");
    assertThat(over.at("summary.overBudget")).isEqualTo(true);
    assertThat(over.at("summary.budgetUsedPercent")).isEqualTo(111);
    assertThat(post(items, item("Pão", "1", "UNIT", "8.00"), user).status())
        .isEqualTo(HttpStatus.CREATED);
  }

  @Test
  void editsAndRemovesLines() {
    TestUser user = registerUser();
    String id = startSession(user, "200.50");
    String items = "/api/shopping-sessions/" + id + "/cart-items";
    Json added = post(items, packaged("Café", "Pilão", "500", "G", "4", "13.90"), user);
    String itemPath = items + "/" + added.string("items.0.id");

    Json edited =
        patch(itemPath, Map.of("quantity", "2", "priceAmount", "12.89", "brand", ""), user);
    assertThat(edited.string("items.0.lineTotal")).isEqualTo("25.78");
    assertThat(edited.string("items.0.quantity")).isEqualTo("2");
    assertThat(edited.map("items.0")).doesNotContainKey("brand");
    assertThat(edited.string("summary.totalAmount")).isEqualTo("25.78");
    assertThat(patch(itemPath, Map.of("name", " "), user).code()).isEqualTo("INVALID_CART_ITEM");

    Json removed = delete(itemPath, user);
    assertThat(removed.status()).isEqualTo(HttpStatus.OK);
    assertThat(removed.list("items")).isEmpty();
    assertThat(removed.string("summary.totalAmount")).isEqualTo("0.00");

    Json removedAgain = delete(itemPath, user);
    assertThat(removedAgain.status()).as("DELETE is idempotent").isEqualTo(HttpStatus.OK);
    assertThat(patch(itemPath, Map.of("quantity", "1"), user).code())
        .isEqualTo("CART_ITEM_NOT_FOUND");
  }

  @Test
  void cartBelongsToTheSessionOwnerAndOnlyWhileActive() {
    TestUser owner = registerUser();
    TestUser other = registerUser();
    String id = startSession(owner, null);
    String items = "/api/shopping-sessions/" + id + "/cart-items";
    String itemId = post(items, item("Arroz", "1", "UNIT", "6.80"), owner).string("items.0.id");

    assertThat(post(items, item("Feijão", "1", "UNIT", "8.00"), other).code())
        .isEqualTo("SHOPPING_SESSION_NOT_FOUND");
    assertThat(delete(items + "/" + itemId, other).status()).isEqualTo(HttpStatus.NOT_FOUND);

    String otherSession = startSession(other, null);
    assertThat(
            delete("/api/shopping-sessions/" + otherSession + "/cart-items/" + itemId, other)
                .code())
        .isEqualTo("CART_ITEM_NOT_FOUND");

    post("/api/shopping-sessions/" + id + "/cancel", null, owner);
    assertThat(post(items, item("Feijão", "1", "UNIT", "8.00"), owner).code())
        .isEqualTo("SHOPPING_SESSION_NOT_ACTIVE");
  }

  @Test
  void acceptsDecimalsAsJsonNumbersToo() {
    TestUser user = registerUser();
    String items = "/api/shopping-sessions/" + startSession(user, null) + "/cart-items";
    Map<String, Object> numeric = new HashMap<>();
    numeric.put("name", "Banana");
    numeric.put("quantity", 0.738);
    numeric.put("unit", "KG");
    numeric.put("priceAmount", 6.99);

    Json added = post(items, numeric, user);

    assertThat(added.string("items.0.quantity")).isEqualTo("0.738");
    assertThat(added.string("items.0.lineTotal")).isEqualTo("5.16");
    assertThat(List.of(added.string("items.0.priceAmount"))).containsExactly("6.99");
  }
}
