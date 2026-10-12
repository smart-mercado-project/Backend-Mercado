package com.mercado.backend.flows;

import static org.assertj.core.api.Assertions.assertThat;

import com.mercado.backend.auth.repository.UserRepository;
import com.mercado.backend.support.FakeCatalogTestSupport;
import com.mercado.backend.support.FakeProductCatalogProvider;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

/** HTTP journey for the Figma Market List, active purchase, and purchase-history screens. */
class ShoppingListFlowTest extends FakeCatalogTestSupport {
  @Autowired JdbcTemplate jdbc;
  @Autowired UserRepository users;

  private final List<TestUser> testUsers = new ArrayList<>();
  private final List<String> testBarcodes = new ArrayList<>();

  @AfterEach
  void removeRowsInsertedByThisFlow() {
    for (TestUser user : testUsers) {
      UUID userId =
          users
              .findByEmail(user.email())
              .map(com.mercado.backend.auth.model.User::getId)
              .orElse(null);
      if (userId == null) continue;
      jdbc.update(
          "DELETE FROM purchase_lines WHERE purchase_id IN (SELECT id FROM purchases WHERE user_id = ?)",
          userId);
      jdbc.update("DELETE FROM purchases WHERE user_id = ?", userId);
      jdbc.update(
          "DELETE FROM cart_item_substitutions WHERE shopping_session_id IN (SELECT id FROM shopping_sessions WHERE user_id = ?)",
          userId);
      jdbc.update(
          "DELETE FROM cart_items WHERE shopping_session_id IN (SELECT id FROM shopping_sessions WHERE user_id = ?)",
          userId);
      jdbc.update(
          "DELETE FROM session_list_items WHERE shopping_session_id IN (SELECT id FROM shopping_sessions WHERE user_id = ?)",
          userId);
      jdbc.update("DELETE FROM shopping_sessions WHERE user_id = ?", userId);
      jdbc.update(
          "DELETE FROM shopping_list_items WHERE shopping_list_id IN (SELECT id FROM shopping_lists WHERE user_id = ?)",
          userId);
      jdbc.update("DELETE FROM shopping_lists WHERE user_id = ?", userId);
      jdbc.update("DELETE FROM price_observations WHERE created_by_user_id = ?", userId);
      jdbc.update("DELETE FROM users WHERE id = ?", userId);
      assertThat(count("SELECT count(*) FROM shopping_sessions WHERE user_id = ?", userId))
          .isZero();
      assertThat(count("SELECT count(*) FROM shopping_lists WHERE user_id = ?", userId)).isZero();
      assertThat(count("SELECT count(*) FROM purchases WHERE user_id = ?", userId)).isZero();
      assertThat(
              count("SELECT count(*) FROM price_observations WHERE created_by_user_id = ?", userId))
          .isZero();
    }
    for (String barcode : testBarcodes) cleanCatalogRows(barcode);
    testUsers.clear();
    testBarcodes.clear();
  }

  @Test
  void marketListIsPrivateEditableOrderedAndSoftDeleted() {
    TestUser owner = trackedUser();
    TestUser other = trackedUser();

    Json created = post("/api/shopping-lists", Map.of("name", "Feira"), owner);
    assertThat(created.status()).isEqualTo(HttpStatus.CREATED);
    String listId = created.string("id");
    assertThat(created.at("itemCount")).isEqualTo(0);

    Json first =
        post(
            "/api/shopping-lists/" + listId + "/items",
            Map.of("name", "Arroz", "plannedQuantity", "2", "plannedUnit", "KG"),
            owner);
    String firstId = first.string("items.0.id");
    Json duplicate =
        post(
            "/api/shopping-lists/" + listId + "/items",
            Map.of("name", "Arroz", "plannedQuantity", "2", "plannedUnit", "KG"),
            owner);
    String duplicateId = duplicate.string("items.1.id");
    assertThat(duplicate.list("items")).hasSize(2);
    assertThat(firstId).isNotEqualTo(duplicateId);

    Json edited =
        put(
            "/api/shopping-lists/" + listId + "/items/" + firstId,
            Map.of("name", "Arroz integral", "plannedQuantity", "1", "plannedUnit", "PACKAGE"),
            owner);
    assertThat(edited.string("items.0.name")).isEqualTo("Arroz integral");
    assertThat(edited.string("items.0.plannedQuantity")).isEqualTo("1");

    Json reordered =
        put(
            "/api/shopping-lists/" + listId + "/items/order",
            Map.of("itemIds", List.of(duplicateId, firstId)),
            owner);
    assertThat(reordered.string("items.0.id")).isEqualTo(duplicateId);
    assertThat(reordered.string("items.1.id")).isEqualTo(firstId);
    assertThat(
            put(
                    "/api/shopping-lists/" + listId + "/items/order",
                    Map.of("itemIds", List.of(firstId, firstId)),
                    owner)
                .code())
        .isEqualTo("INVALID_SHOPPING_LIST");

    assertThat(get("/api/shopping-lists/" + listId, other).status())
        .isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(request(HttpMethod.GET, "/api/shopping-lists", null, other, List.class).getBody())
        .isEmpty();

    String ownerId = userId(owner).toString();
    assertThat(
            count(
                "SELECT count(*) FROM shopping_list_items WHERE shopping_list_id = ?",
                UUID.fromString(listId)))
        .isEqualTo(2);
    assertThat(delete("/api/shopping-lists/" + listId, owner).status())
        .isEqualTo(HttpStatus.NO_CONTENT);
    assertThat(delete("/api/shopping-lists/" + listId, owner).status())
        .isEqualTo(HttpStatus.NO_CONTENT);
    assertThat(get("/api/shopping-lists/" + listId, owner).status())
        .isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(post("/api/shopping-sessions", Map.of("shoppingListId", listId), owner).code())
        .isEqualTo("SHOPPING_LIST_NOT_FOUND");
    assertThat(
            count(
                "SELECT count(*) FROM shopping_lists WHERE id = ? AND user_id = ? AND deleted_at IS NOT NULL",
                UUID.fromString(listId),
                UUID.fromString(ownerId)))
        .isEqualTo(1);
    assertThat(
            count(
                "SELECT count(*) FROM shopping_sessions WHERE user_id = ?",
                UUID.fromString(ownerId)))
        .isZero();
  }

  @Test
  void figmaMarketListToCartSubstitutionAndHistoricalChecklist() {
    TestUser shopper = trackedUser();
    String barcode =
        externalProduct(
            FakeProductCatalogProvider.FOOD,
            "Café torrado",
            "Pilão",
            "500",
            "G",
            "pantry-coffee-and-tea");
    testBarcodes.add(barcode);
    String skuId = get("/api/catalog/lookup?barcode=" + barcode, shopper).string("sku.id");

    // Market List: create, add a selected SKU and generic intent, then retain a duplicate.
    Json created = post("/api/shopping-lists", Map.of("name", "Compra do mês"), shopper);
    String listId = created.string("id");
    Json withCoffee =
        post(
            "/api/shopping-lists/" + listId + "/items",
            Map.of("skuId", skuId, "plannedQuantity", "2", "plannedUnit", "PACKAGE"),
            shopper);
    String coffeePlanId = withCoffee.string("items.0.id");
    Json withMilk =
        post(
            "/api/shopping-lists/" + listId + "/items",
            Map.of("name", "Leite", "plannedQuantity", "2", "plannedUnit", "L"),
            shopper);
    String milkPlanId = withMilk.string("items.1.id");
    Json withDuplicate =
        post(
            "/api/shopping-lists/" + listId + "/items",
            Map.of("name", "Leite", "plannedQuantity", "2", "plannedUnit", "L"),
            shopper);
    String duplicatePlanId = withDuplicate.string("items.2.id");
    put(
        "/api/shopping-lists/" + listId + "/items/order",
        Map.of("itemIds", List.of(duplicatePlanId, milkPlanId, coffeePlanId)),
        shopper);

    // New purchase / start screen: budget belongs to the session; entries become snapshots.
    Json session =
        post(
            "/api/shopping-sessions",
            Map.of("budgetAmount", "30.00", "shoppingListId", listId),
            shopper);
    assertThat(session.status()).isEqualTo(HttpStatus.CREATED);
    String sessionId = session.string("id");
    String base = "/api/shopping-sessions/" + sessionId;
    assertThat(session.string("shoppingListName")).isEqualTo("Compra do mês");
    assertThat(session.list("checklist")).hasSize(3);
    String milkSessionItemId = session.string("checklist.1.id");
    String coffeeSessionItemId = session.string("checklist.2.id");
    assertThat(session.string("checklist.0.sourceListItemId")).isEqualTo(duplicatePlanId);
    assertThat(session.string("checklist.1.sourceListItemId")).isEqualTo(milkPlanId);
    assertThat(session.string("checklist.2.sourceListItemId")).isEqualTo(coffeePlanId);
    assertThat(milkSessionItemId).isNotEqualTo(milkPlanId);
    assertThat(session.string("checklist.2.skuId")).isEqualTo(skuId);
    assertThat(session.string("checklist.2.packageContent.quantity")).isEqualTo("500");

    // Cart/checklist sheet: selecting or linking a product leaves the manual state PENDING.
    Json withMilkInCart = post(base + "/cart-items", item("Leite", "2", "L", "5.00"), shopper);
    String sourceCartId = withMilkInCart.string("items.0.id");
    assertThat(withMilkInCart.string("checklist.1.status")).isEqualTo("PENDING");
    assertThat(
            patch(
                    base + "/cart-items/" + sourceCartId + "/checklist-link",
                    Map.of("sessionListItemId", milkSessionItemId),
                    shopper)
                .string("items.0.sessionListItemId"))
        .isEqualTo(milkSessionItemId);
    assertThat(
            patch(
                    base + "/checklist-items/" + milkSessionItemId,
                    Map.of("status", "CHECKED"),
                    shopper)
                .string("checklist.1.status"))
        .isEqualTo("CHECKED");

    Json withCoffeeInCart =
        post(
            base + "/cart-items",
            Map.of(
                "skuId",
                skuId,
                "sessionListItemId",
                coffeeSessionItemId,
                "quantity",
                "2",
                "unit",
                "PACKAGE",
                "priceAmount",
                "10.00"),
            shopper);
    String coffeeCartId = withCoffeeInCart.string("items.1.id");
    assertThat(withCoffeeInCart.string("checklist.2.status")).isEqualTo("PENDING");
    Json coffeeChecked =
        patch(
            base + "/checklist-items/" + coffeeSessionItemId, Map.of("status", "CHECKED"), shopper);
    assertThat(coffeeChecked.string("checklist.2.status")).isEqualTo("CHECKED");
    assertThat(
            patch(
                    base + "/checklist-items/" + milkSessionItemId,
                    Map.of("status", "SKIPPED"),
                    shopper)
                .code())
        .isEqualTo("CHECKLIST_ITEM_HAS_ACTIVE_CART_ITEMS");

    // Choosing a substitute for an already added item carries its checklist link and leaves the
    // manual CHECKED status alone. The second duplicate remains an independent pending intent.
    Json substituted =
        post(
            base + "/cart-items/" + sourceCartId + "/substitutions",
            Map.of("replacement", item("Leite sem lactose", "2", "L", "6.00")),
            shopper);
    String replacementId = cartItemIdForChecklist(substituted, milkSessionItemId);
    assertThat(replacementId).isNotEqualTo(sourceCartId);
    assertThat(cartItemChecklistIdForChecklist(substituted, milkSessionItemId))
        .isEqualTo(milkSessionItemId);
    assertThat(substituted.string("checklist.1.status")).isEqualTo("CHECKED");
    assertThat(substituted.list("checklist.1.activeCartItemIds")).containsExactly(replacementId);
    assertThat(substituted.string("summary.totalAmount")).isEqualTo("32.00");
    assertThat(substituted.at("summary.overBudget")).isEqualTo(true);

    // Review / complete / history: only active lines are purchased and are linked back to plans.
    Json review = get(base, shopper);
    assertThat(review.string("summary.totalAmount")).isEqualTo("32.00");
    Json completed = post(base + "/complete", null, shopper);
    assertThat(completed.status()).isEqualTo(HttpStatus.CREATED);
    assertThat(completed.at("lineCount")).isEqualTo(2);
    assertThat(completed.list("checklist")).hasSize(3);
    assertThat(completed.string("checklist.1.status")).isEqualTo("CHECKED");
    assertThat(completed.list("checklist.1.purchasedLineIds")).hasSize(1);
    assertThat(completed.list("checklist.0.purchasedLineIds")).isEmpty();
    assertThat(completed.string("lines.0.sessionListItemId"))
        .isIn(milkSessionItemId, coffeeSessionItemId);
    assertThat(get("/api/purchases/" + completed.string("id"), shopper).string("shoppingListName"))
        .isEqualTo("Compra do mês");

    UUID userId = userId(shopper);
    assertThat(
            count(
                "SELECT count(*) FROM shopping_sessions WHERE user_id = ? AND id = ?",
                userId,
                UUID.fromString(sessionId)))
        .isEqualTo(1);
    assertThat(
            count(
                "SELECT count(*) FROM session_list_items WHERE shopping_session_id = ?",
                UUID.fromString(sessionId)))
        .isEqualTo(3);
    assertThat(
            count(
                "SELECT count(*) FROM cart_items WHERE shopping_session_id = ? AND status = 'ACTIVE'",
                UUID.fromString(sessionId)))
        .isEqualTo(2);
    assertThat(
            count(
                "SELECT count(*) FROM purchase_lines WHERE purchase_id = ? AND session_list_item_id IS NOT NULL",
                UUID.fromString(completed.string("id"))))
        .isEqualTo(2);

    // Lists stay editable after purchase; rename and soft delete do not rewrite history.
    assertThat(
            patch("/api/shopping-lists/" + listId, Map.of("name", "Compra renomeada"), shopper)
                .string("name"))
        .isEqualTo("Compra renomeada");
    assertThat(get("/api/purchases/" + completed.string("id"), shopper).string("shoppingListName"))
        .isEqualTo("Compra do mês");
    delete("/api/shopping-lists/" + listId, shopper);
    assertThat(get("/api/purchases/" + completed.string("id"), shopper).string("checklist.1.name"))
        .isEqualTo("Leite");
    assertThat(
            count(
                "SELECT count(*) FROM shopping_lists WHERE id = ? AND deleted_at IS NOT NULL",
                UUID.fromString(listId)))
        .isEqualTo(1);
    assertThat(
            count(
                "SELECT count(*) FROM session_list_items WHERE shopping_session_id = ? AND shopping_list_item_id IS NOT NULL",
                UUID.fromString(sessionId)))
        .isEqualTo(3);
    assertThat(coffeeCartId).isNotBlank();
  }

  @Test
  void emptyListStartsSessionButCannotCompleteWithoutCartLines() {
    TestUser shopper = trackedUser();
    String listId =
        post("/api/shopping-lists", Map.of("name", "Lista vazia"), shopper).string("id");

    Json started = post("/api/shopping-sessions", Map.of("shoppingListId", listId), shopper);
    assertThat(started.status()).isEqualTo(HttpStatus.CREATED);
    assertThat(started.list("checklist")).isEmpty();
    assertThat(
            post("/api/shopping-sessions/" + started.string("id") + "/complete", null, shopper)
                .code())
        .isEqualTo("EMPTY_CART");
  }

  private TestUser trackedUser() {
    TestUser user = registerUser();
    testUsers.add(user);
    return user;
  }

  private UUID userId(TestUser user) {
    return users.findByEmail(user.email()).orElseThrow().getId();
  }

  private int count(String sql, Object... parameters) {
    return jdbc.queryForObject(sql, Integer.class, parameters);
  }

  private String cartItemIdForChecklist(Json response, String checklistId) {
    return response.list("items").stream()
        .map(Map.class::cast)
        .filter(item -> checklistId.equals(item.get("sessionListItemId")))
        .map(item -> item.get("id").toString())
        .findFirst()
        .orElseThrow();
  }

  private String cartItemChecklistIdForChecklist(Json response, String checklistId) {
    return response.list("items").stream()
        .map(Map.class::cast)
        .filter(item -> checklistId.equals(item.get("sessionListItemId")))
        .map(item -> item.get("sessionListItemId").toString())
        .findFirst()
        .orElseThrow();
  }

  private void cleanCatalogRows(String barcode) {
    String normalized = com.mercado.backend.catalog.model.Gtin.parse(barcode).normalized();
    UUID skuId =
        jdbc.query(
            "SELECT id FROM skus WHERE id = (SELECT sku_id FROM product_identifiers WHERE normalized_value = ?)",
            result -> result.next() ? result.getObject(1, UUID.class) : null,
            normalized);
    if (skuId == null) return;
    UUID productId =
        jdbc.queryForObject("SELECT product_id FROM skus WHERE id = ?", UUID.class, skuId);
    jdbc.update("DELETE FROM external_catalog_lookups WHERE normalized_gtin = ?", normalized);
    jdbc.update("DELETE FROM product_identifiers WHERE sku_id = ?", skuId);
    jdbc.update("DELETE FROM sku_comparison_measures WHERE sku_id = ?", skuId);
    jdbc.update("DELETE FROM skus WHERE id = ?", skuId);
    jdbc.update(
        "DELETE FROM products WHERE id = ? AND NOT EXISTS (SELECT 1 FROM skus WHERE product_id = ?)",
        productId,
        productId);
  }
}
