package com.mercado.backend.flows;

import static org.assertj.core.api.Assertions.assertThat;

import com.mercado.backend.support.FakeCatalogTestSupport;
import com.mercado.backend.support.FakeProductCatalogProvider;
import com.mercado.backend.support.TestGtins;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** Container-5 (scanner) and the add form's search, through the real catalog port. */
class CatalogFlowTest extends FakeCatalogTestSupport {
  @Test
  void firstScanStoresTheExternalProductAndLaterScansStayLocal() {
    TestUser user = registerUser();
    String barcode =
        externalProduct(
            FakeProductCatalogProvider.FOOD,
            "Leite Condensado Integral Moça",
            "Nestlé",
            "395",
            "G",
            "dairy-and-deli-milk");

    Json found = get("/api/catalog/lookup?barcode=" + barcode, user);

    assertThat(found.status()).isEqualTo(HttpStatus.OK);
    assertThat(found.at("found")).isEqualTo(true);
    assertThat(found.string("sku.name")).isEqualTo("Leite Condensado Integral Moça");
    assertThat(found.string("sku.brand")).isEqualTo("Nestlé");
    assertThat(found.at("sku.packageContent")).isEqualTo(Map.of("quantity", "395", "unit", "G"));
    assertThat(found.string("sku.sellingMode")).isEqualTo("FIXED_PACKAGE");
    assertThat(found.string("sku.catalogStatus")).isEqualTo("PROVISIONAL");
    assertThat(found.at("sku.category"))
        .isEqualTo(
            Map.of("slug", "dairy-and-deli-milk", "name", "Milk", "path", "Dairy & Deli > Milk"));
    assertThat(found.string("sku.source.displayName")).isEqualTo("Fake Food Facts");
    assertThat(found.string("sku.source.licenseName")).isEqualTo("ODbL 1.0");
    assertThat(found.at("sku.contributedByShoppers")).isEqualTo(false);
    assertThat(found.body().toString()).doesNotContain("price");

    assertThat(get("/api/catalog/lookup?barcode=" + barcode, user).string("sku.id"))
        .isEqualTo(found.string("sku.id"));
    assertThat(catalog.calls(barcode)).isEqualTo(1);
  }

  @Test
  void unknownCodesAreCachedAndAnswerNotFound() {
    TestUser user = registerUser();
    String barcode = TestGtins.next();

    Json missing = get("/api/catalog/lookup?barcode=" + barcode, user);

    assertThat(missing.status()).isEqualTo(HttpStatus.OK);
    assertThat(missing.body()).isEqualTo(Map.of("found", false, "barcode", barcode));
    get("/api/catalog/lookup?barcode=" + barcode, user);
    assertThat(catalog.calls(barcode)).as("negative answer is cached").isEqualTo(1);
  }

  @Test
  void providerFailureFallsBackToManualEntryAndIsRetriedLater() {
    TestUser user = registerUser();
    String barcode =
        externalProduct(FakeProductCatalogProvider.FOOD, "Arroz", "Camil", "1", "KG", null);
    catalog.givenFailure(barcode);

    assertThat(get("/api/catalog/lookup?barcode=" + barcode, user).at("found")).isEqualTo(false);
    get("/api/catalog/lookup?barcode=" + barcode, user);
    assertThat(catalog.calls(barcode)).as("errors suppress requests for a while").isEqualTo(1);
  }

  @Test
  void productFromLaterSourceKeepsItsAttributionAndUnknownSlugIsIgnored() {
    TestUser user = registerUser();
    String barcode =
        externalProduct(
            FakeProductCatalogProvider.BEAUTY, "Shampoo", "Clear", null, null, "no-such-slug");

    Json found = get("/api/catalog/lookup?barcode=" + barcode, user);

    assertThat(found.string("sku.source.code")).isEqualTo(FakeProductCatalogProvider.BEAUTY);
    assertThat(found.string("sku.sellingMode")).isEqualTo("UNIT");
    assertThat(found.body().toString()).doesNotContain("category");
  }

  @Test
  void rejectsInvalidBarcodes() {
    TestUser user = registerUser();
    assertThat(get("/api/catalog/lookup?barcode=7891000100104", user).code())
        .isEqualTo("INVALID_GTIN");
    assertThat(get("/api/catalog/lookup?barcode=2001234567893", user).code())
        .isEqualTo("INVALID_GTIN");
    assertThat(get("/api/catalog/lookup", user).code()).isEqualTo("MALFORMED_REQUEST");
    assertThat(get("/api/catalog/lookup?barcode=7891000100103", null).status())
        .isEqualTo(HttpStatus.UNAUTHORIZED);
  }

  @Test
  void searchIgnoresCaseAndAccentsAndMatchesBarcodePrefixes() {
    TestUser user = registerUser();
    String marker = "Zx" + System.nanoTime();
    String barcode =
        externalProduct(
            FakeProductCatalogProvider.FOOD, "Café Torrado " + marker, "Pilão", "500", "G", null);
    get("/api/catalog/lookup?barcode=" + barcode, user);

    assertThat(get("/api/catalog/skus?q=cafe pilao " + marker.toLowerCase(), user).list("items"))
        .hasSize(1);
    assertThat(get("/api/catalog/skus?q=" + marker + " melitta", user).list("items")).isEmpty();
    assertThat(get("/api/catalog/skus?q=" + barcode.substring(0, 12), user).list("items"))
        .hasSize(1);
    assertThat(get("/api/catalog/skus?q=%25", user).status()).isEqualTo(HttpStatus.OK);
  }

  @Test
  void addingAScannedProductUsesCatalogSnapshotsButTheShopperPrice() {
    TestUser user = registerUser();
    String barcode =
        externalProduct(FakeProductCatalogProvider.FOOD, "Café Pilão", "Pilão", "500", "G", null);
    String skuId = get("/api/catalog/lookup?barcode=" + barcode, user).string("sku.id");
    String items = "/api/shopping-sessions/" + startSession(user, null) + "/cart-items";

    Json added =
        post(
            items,
            Map.of("skuId", skuId, "quantity", "2", "unit", "PACKAGE", "priceAmount", "13.90"),
            user);

    assertThat(added.string("items.0.skuId")).isEqualTo(skuId);
    assertThat(added.string("items.0.name")).isEqualTo("Café Pilão");
    assertThat(added.at("items.0.packageContent"))
        .isEqualTo(Map.of("quantity", "500", "unit", "G"));
    assertThat(added.string("items.0.comparablePrice.amount")).isEqualTo("27.80");
    assertThat(added.string("items.0.source.displayName")).isEqualTo("Fake Food Facts");
    assertThat(added.at("items.0.contributedByShoppers")).isEqualTo(false);

    Json overridden =
        post(
            items,
            Map.of(
                "skuId",
                skuId,
                "name",
                "Café do jeito que li",
                "quantity",
                "1",
                "unit",
                "PACKAGE",
                "priceAmount",
                "14.00"),
            user);
    assertThat(overridden.string("items.1.name")).isEqualTo("Café do jeito que li");
  }

  @Test
  void unknownScannedCodeBecomesASharedShopperProduct() {
    TestUser author = registerUser();
    TestUser neighbour = registerUser();
    String barcode = TestGtins.next();
    String items = "/api/shopping-sessions/" + startSession(author, null) + "/cart-items";

    assertThat(
            post(
                    items,
                    Map.of(
                        "barcode", barcode, "quantity", "1", "unit", "UNIT", "priceAmount", "4.50"),
                    author)
                .code())
        .isEqualTo("INVALID_CART_ITEM");

    Map<String, Object> manual = packaged("Biscoito da padaria", "Local", "200", "G", "1", "4.50");
    manual.put("barcode", barcode);
    Json added = post(items, manual, author);
    assertThat(added.string("items.0.skuId")).isNotNull();
    assertThat(added.at("items.0.contributedByShoppers")).isEqualTo(true);

    Json lookup = get("/api/catalog/lookup?barcode=" + barcode, neighbour);
    assertThat(lookup.at("found")).isEqualTo(true);
    assertThat(lookup.string("sku.name")).isEqualTo("Biscoito da padaria");
    assertThat(lookup.at("sku.contributedByShoppers")).isEqualTo(true);
    assertThat(lookup.body().toString()).doesNotContain("source=");
    assertThat(catalog.calls(barcode)).as("an unknown code never reached the provider").isZero();
  }

  @Test
  void concurrentFirstScansCreateOneProduct() throws Exception {
    TestUser user = registerUser();
    String barcode =
        externalProduct(FakeProductCatalogProvider.FOOD, "Feijão", "Kicaldo", "1", "KG", null);
    ExecutorService pool = Executors.newFixedThreadPool(6);
    try {
      List<Callable<String>> scans = new ArrayList<>();
      for (int i = 0; i < 6; i++) {
        scans.add(() -> get("/api/catalog/lookup?barcode=" + barcode, user).string("sku.id"));
      }
      Set<String> ids = new HashSet<>();
      for (Future<String> scan : pool.invokeAll(scans)) {
        ids.add(scan.get());
      }
      assertThat(ids).hasSize(1).doesNotContainNull();
    } finally {
      pool.shutdownNow();
    }
  }
}
