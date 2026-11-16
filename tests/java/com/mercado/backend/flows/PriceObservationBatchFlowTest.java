package com.mercado.backend.flows;

import static org.assertj.core.api.Assertions.assertThat;

import com.mercado.backend.support.FakeCatalogTestSupport;
import com.mercado.backend.support.FakeProductCatalogProvider;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** The prices seen while comparing products, recorded at once and privately. */
class PriceObservationBatchFlowTest extends FakeCatalogTestSupport {
  private static final String BATCH = "/api/price-observations/batch";

  @Test
  void recordsSeveralPricesAtOnceForTheShopperOnly() {
    TestUser shopper = registerUser();
    TestUser other = registerUser();
    String small = skuOf(shopper, "Café 500 g", "500", "G");
    String large = skuOf(shopper, "Café 1 kg", "1", "KG");

    Json recorded =
        post(
            BATCH,
            Map.of(
                "items",
                List.of(
                    Map.of("skuId", small, "amount", "13.90"),
                    Map.of("skuId", large, "amount", "24.90"))),
            shopper);

    assertThat(recorded.status()).isEqualTo(HttpStatus.CREATED);
    assertThat(recorded.list("items")).hasSize(2);
    assertThat(recorded.string("items.1.amount")).isEqualTo("24.90");
    assertThat(recorded.string("items.1.unit")).isEqualTo("PACKAGE");

    assertThat(get("/api/price-observations", shopper).list("items")).hasSize(2);
    assertThat(get("/api/price-observations", other).list("items")).isEmpty();
  }

  @Test
  void recordsNoneWhenOneNamesAnUnknownProduct() {
    TestUser shopper = registerUser();
    String small = skuOf(shopper, "Café 500 g", "500", "G");

    Json refused =
        post(
            BATCH,
            Map.of(
                "items",
                List.of(
                    Map.of("skuId", small, "amount", "13.90"),
                    Map.of("skuId", UUID.randomUUID().toString(), "amount", "9.90"))),
            shopper);

    assertThat(refused.status()).isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(get("/api/price-observations", shopper).list("items")).isEmpty();
  }

  @Test
  void refusesAnEmptyOrOversizedBatch() {
    TestUser shopper = registerUser();
    String small = skuOf(shopper, "Café 500 g", "500", "G");

    assertThat(post(BATCH, Map.of("items", List.of()), shopper).status())
        .isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(
            post(
                    BATCH,
                    Map.of(
                        "items",
                        Collections.nCopies(21, Map.of("skuId", small, "amount", "13.90"))),
                    shopper)
                .status())
        .isEqualTo(HttpStatus.BAD_REQUEST);
  }

  private String skuOf(TestUser user, String name, String quantity, String unit) {
    String code =
        externalProduct(
            FakeProductCatalogProvider.FOOD,
            name,
            "Marca",
            quantity,
            unit,
            "pantry-coffee-and-tea");
    return get("/api/catalog/lookup?barcode=" + code, user).string("sku.id");
  }
}
