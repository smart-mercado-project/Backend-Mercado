package com.mercado.backend.flows;

import static org.assertj.core.api.Assertions.assertThat;

import com.mercado.backend.support.FakeCatalogTestSupport;
import com.mercado.backend.support.FakeProductCatalogProvider;
import com.mercado.backend.support.TestGtins;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/**
 * The front-end pipeline of the prototype screens, request by request, as the app would send it.
 * Each step names the screen (Downloads/Container-*) and checks what that screen renders.
 */
class PurchaseJourneyFlowTest extends FakeCatalogTestSupport {
  @Test
  void shopperGoesFromNewPurchaseToCompletedPurchase() {
    TestUser shopper = registerUser();
    String coffeeBarcode =
        externalProduct(
            FakeProductCatalogProvider.FOOD,
            "Café Torrado e Moído Tradicional",
            "Pilão",
            "500",
            "G",
            "pantry-coffee-and-tea");

    // Purchase tab: no active session yet, so the app opens "Nova compra" (Container).
    assertThat(get("/api/shopping-sessions/active", shopper).status())
        .isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(get("/api/measurement-units", shopper).list("items")).isNotEmpty();

    // Container: "Teto de gastos R$ 200,50" + "Iniciar compra".
    Json session = post("/api/shopping-sessions", Map.of("budgetAmount", "200.50"), shopper);
    assertThat(session.status()).isEqualTo(HttpStatus.CREATED);
    String base = "/api/shopping-sessions/" + session.string("id");

    // Container-5: the scanner reads the coffee; the form is prefilled, never the price.
    Json scan = get("/api/catalog/lookup?barcode=" + coffeeBarcode, shopper);
    assertThat(scan.at("found")).isEqualTo(true);
    assertThat(scan.at("sku.packageContent")).isEqualTo(Map.of("quantity", "500", "unit", "G"));
    String skuId = scan.string("sku.id");

    // Container-3: shopper confirms 4 packages at R$ 13,90; the card shows R$ 55,60 and R$
    // 27,80/kg.
    Json withCoffee =
        post(
            base + "/cart-items",
            Map.of("skuId", skuId, "quantity", "4", "unit", "PACKAGE", "priceAmount", "13.90"),
            shopper);
    assertThat(withCoffee.string("items.0.lineTotal")).isEqualTo("55.60");
    assertThat(withCoffee.string("items.0.comparablePrice.amount")).isEqualTo("27.80");

    // Container-5 again: an unknown code returns found=false; manual entry stays private.
    String unknown = TestGtins.next();
    assertThat(get("/api/catalog/lookup?barcode=" + unknown, shopper).at("found")).isEqualTo(false);
    Map<String, Object> melitta =
        packaged("Café torrado e moído", "Melitta", "500", "G", "4", "13.90");
    melitta.put("barcode", unknown);
    melitta.put("variant", "Tradicional");
    Json withBoth = post(base + "/cart-items", melitta, shopper);

    // Container-1: header "R$ 111,20", "Restante R$ 89,30", "55% usado", 2 items.
    assertThat(withBoth.at("summary"))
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
    assertThat(withBoth.string("items.1.skuId")).isNull();
    assertThat(withBoth.map("items.1")).doesNotContainKey("contributedByShoppers");

    // Container-1 "Editar": 3 packages instead of 4; "Remover" a mistaken extra line.
    String melittaId = withBoth.string("items.1.id");
    assertThat(
            patch(base + "/cart-items/" + melittaId, Map.of("quantity", "3"), shopper)
                .string("summary.totalAmount"))
        .isEqualTo("97.30");
    String extra =
        post(base + "/cart-items", item("Pão francês", "0.5", "KG", "15.99"), shopper)
            .string("items.2.id");
    assertThat(delete(base + "/cart-items/" + extra, shopper).list("items")).hasSize(2);

    // Container-7: comparing Melitta with a cheaper option and choosing it.
    Json compared =
        post(
            base + "/cart-items/" + melittaId + "/substitutions",
            Map.of(
                "replacement",
                packaged("Café torrado e moído", "Melitta", "1", "KG", "1", "25.00")),
            shopper);
    assertThat(compared.string("substitutions.0.estimatedSavingsAmount")).isEqualTo("16.70");
    assertThat(compared.string("summary.totalAmount")).isEqualTo("80.60");

    // Budget change on the way: the ceiling is informational and can go below the total.
    Json over = patch(base, Map.of("budgetAmount", "75.00"), shopper);
    assertThat(over.string("summary.remainingAmount")).isEqualTo("-5.60");
    assertThat(over.at("summary.overBudget")).isEqualTo(true);

    // Container-2: review shows the same total the server will record.
    Json review = get(base, shopper);
    assertThat(review.string("summary.totalAmount")).isEqualTo("80.60");

    // Container-2 "Confirmar e Finalizar Compra" -> Container-6 "Compra concluída".
    Json purchase = post(base + "/complete", null, shopper);
    assertThat(purchase.status()).isEqualTo(HttpStatus.CREATED);
    assertThat(purchase.string("totalAmount")).isEqualTo("80.60");
    assertThat(purchase.string("budgetAmount")).isEqualTo("75.00");
    assertThat(purchase.string("remainingAmount")).isEqualTo("-5.60");
    assertThat(purchase.at("lineCount")).isEqualTo(2);
    assertThat(purchase.at("completedAt")).isNotNull();

    // A retried "Confirmar" after a timeout returns the same purchase.
    assertThat(post(base + "/complete", null, shopper).string("id"))
        .isEqualTo(purchase.string("id"));

    // Next trip, Container-4 "Pesquisar itens anteriores": last prices to prefill, with dates.
    assertThat(get("/api/shopping-sessions/active", shopper).status())
        .isEqualTo(HttpStatus.NOT_FOUND);
    startSession(shopper, null);
    Json history = get("/api/me/item-history?q=cafe", shopper);
    assertThat(history.list("items")).hasSize(2);
    assertThat(history.list("items"))
        .extracting(entry -> ((Map<?, ?>) entry).get("lastPrice"))
        .allSatisfy(
            price -> assertThat(price.toString()).contains("amount=", "unit=", "observedAt="));
    assertThat(get("/api/purchases", shopper).at("total")).isEqualTo(1);
  }
}
