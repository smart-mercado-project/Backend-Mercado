package com.mercado.backend.flows;

import static org.assertj.core.api.Assertions.assertThat;

import com.mercado.backend.support.FakeCatalogTestSupport;
import com.mercado.backend.support.FakeProductCatalogProvider;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** End-to-end HTTP flow tests for US12 (UC020): product price comparison. */
class ProductComparisonFlowTest extends FakeCatalogTestSupport {

  @Test
  void comparesMultipleProductsAcrossPackageSizesHandlesMissingAndIncompatibleAndPreservesBasket() {
    TestUser shopper = registerUser();
    TestUser otherUser = registerUser();

    String coffee500gCode =
        externalProduct(
            FakeProductCatalogProvider.FOOD,
            "Café Pilão",
            "Pilão",
            "500",
            "G",
            "pantry-coffee-and-tea");
    String coffee250gCode =
        externalProduct(
            FakeProductCatalogProvider.FOOD,
            "Café Melitta",
            "Melitta",
            "250",
            "G",
            "pantry-coffee-and-tea");
    String coffee1kgCode =
        externalProduct(
            FakeProductCatalogProvider.FOOD,
            "Café 3 Corações",
            "3 Corações",
            "1",
            "KG",
            "pantry-coffee-and-tea");
    String coffeeUnobservedCode =
        externalProduct(
            FakeProductCatalogProvider.FOOD,
            "Café Caboclo",
            "Caboclo",
            "500",
            "G",
            "pantry-coffee-and-tea");
    String soda2LCode =
        externalProduct(
            FakeProductCatalogProvider.FOOD,
            "Coca-Cola",
            "Coca-Cola",
            "2",
            "L",
            "beverages-soft-drinks");

    String coffee500gSku =
        get("/api/catalog/lookup?barcode=" + coffee500gCode, shopper).string("sku.id");
    String coffee250gSku =
        get("/api/catalog/lookup?barcode=" + coffee250gCode, shopper).string("sku.id");
    String coffee1kgSku =
        get("/api/catalog/lookup?barcode=" + coffee1kgCode, shopper).string("sku.id");
    String coffeeUnobservedSku =
        get("/api/catalog/lookup?barcode=" + coffeeUnobservedCode, shopper).string("sku.id");
    String soda2LSku = get("/api/catalog/lookup?barcode=" + soda2LCode, shopper).string("sku.id");

    // Record price observations via completed purchase for 500g coffee, 250g coffee, and 2L soda
    String completedSessionId = startSession(shopper, null);
    String completedSessionItems = "/api/shopping-sessions/" + completedSessionId + "/cart-items";
    post(
        completedSessionItems,
        Map.of("skuId", coffee500gSku, "quantity", "1", "unit", "PACKAGE", "priceAmount", "13.90"),
        shopper);
    post(
        completedSessionItems,
        Map.of("skuId", coffee250gSku, "quantity", "1", "unit", "PACKAGE", "priceAmount", "8.50"),
        shopper);
    post(
        completedSessionItems,
        Map.of("skuId", soda2LSku, "quantity", "1", "unit", "PACKAGE", "priceAmount", "9.98"),
        shopper);
    assertThat(
            post("/api/shopping-sessions/" + completedSessionId + "/complete", null, shopper)
                .status())
        .isEqualTo(HttpStatus.CREATED);

    // Record a direct price observation for 1kg coffee without completing a purchase
    Json directObs =
        post(
            "/api/price-observations",
            Map.of("skuId", coffee1kgSku, "amount", "25.00", "unit", "PACKAGE"),
            shopper);
    assertThat(directObs.status()).isEqualTo(HttpStatus.CREATED);
    assertThat(directObs.string("amount")).isEqualTo("25.00");

    // Start an active basket (shopping session) and add an item to verify comparison is read-only
    String activeSessionId = startSession(shopper, "150.00");
    post(
        "/api/shopping-sessions/" + activeSessionId + "/cart-items",
        item("Arroz Branco", "1", "PACKAGE", "22.50"),
        shopper);
    Json basketBefore = get("/api/shopping-sessions/active", shopper);
    assertThat(basketBefore.status()).isEqualTo(HttpStatus.OK);

    // Compare 5 products (more than 3): 3 comparable coffees, 1 missing observation, 1 incompatible
    // unit
    Json comparison =
        post(
            "/api/comparisons",
            Map.of(
                "skuIds",
                List.of(coffee500gSku, coffee250gSku, coffee1kgSku, coffeeUnobservedSku, soda2LSku),
                "referenceSkuId",
                coffee500gSku),
            shopper);

    assertThat(comparison.status()).isEqualTo(HttpStatus.OK);
    assertThat(comparison.string("comparisonUnit")).isEqualTo("KG");
    assertThat(comparison.string("referenceSkuId")).isEqualTo(coffee500gSku);
    assertThat(comparison.string("referenceNormalizedPrice.amount")).isEqualTo("27.80");
    assertThat(comparison.list("items")).hasSize(5);

    assertThat(comparison.string("items.0.status")).isEqualTo("COMPARABLE");
    assertThat(comparison.at("items.0.reference")).isEqualTo(true);
    assertThat(comparison.string("items.0.observedPrice.amount")).isEqualTo("13.90");
    assertThat(comparison.string("items.0.observedPrice.observedAt")).isNotBlank();
    assertThat(comparison.string("items.0.normalizedPrice.amount")).isEqualTo("27.80");
    assertThat(comparison.string("items.0.differenceAmount")).isEqualTo("0.00");
    assertThat(comparison.string("items.0.savingsAmount")).isEqualTo("0.00");

    assertThat(comparison.string("items.1.status")).isEqualTo("COMPARABLE");
    assertThat(comparison.string("items.1.normalizedPrice.amount")).isEqualTo("34.00");
    assertThat(comparison.string("items.1.differenceAmount")).isEqualTo("6.20");
    assertThat(comparison.string("items.1.savingsAmount")).isEqualTo("0.00");

    assertThat(comparison.string("items.2.status")).isEqualTo("COMPARABLE");
    assertThat(comparison.string("items.2.normalizedPrice.amount")).isEqualTo("25.00");
    assertThat(comparison.string("items.2.differenceAmount")).isEqualTo("-2.80");
    assertThat(comparison.string("items.2.savingsAmount")).isEqualTo("2.80");

    assertThat(comparison.string("items.3.status")).isEqualTo("MISSING_OBSERVATION");
    assertThat(comparison.at("items.3.observedPrice")).isNull();
    assertThat(comparison.at("items.3.normalizedPrice")).isNull();

    assertThat(comparison.string("items.4.status")).isEqualTo("INCOMPATIBLE_UNIT");
    assertThat(comparison.string("items.4.observedPrice.amount")).isEqualTo("9.98");
    assertThat(comparison.at("items.4.normalizedPrice")).isNull();

    // Verify GET /api/comparisons and GET /api/comparison-groups also work
    Json getComparison =
        get(
            "/api/comparisons?skuIds="
                + String.join(",", coffee500gSku, coffee1kgSku)
                + "&referenceSkuId="
                + coffee500gSku,
            shopper);
    assertThat(getComparison.status()).isEqualTo(HttpStatus.OK);
    assertThat(getComparison.list("items")).hasSize(2);
    assertThat(get("/api/comparison-groups", shopper).list("items")).hasSizeGreaterThanOrEqualTo(2);

    // Other user does not see shopper's private observations
    Json otherComparison =
        post("/api/comparisons", Map.of("skuIds", List.of(coffee500gSku, coffee1kgSku)), otherUser);
    assertThat(otherComparison.string("items.0.status")).isEqualTo("MISSING_OBSERVATION");
    assertThat(otherComparison.string("items.1.status")).isEqualTo("MISSING_OBSERVATION");

    // Active basket must remain completely untouched
    Json basketAfter = get("/api/shopping-sessions/active", shopper);
    assertThat(basketAfter.body()).isEqualTo(basketBefore.body());
  }
}
