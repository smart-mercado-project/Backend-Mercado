package com.mercado.backend.flows;

import static org.assertj.core.api.Assertions.assertThat;

import com.mercado.backend.catalog.application.CatalogQueryService;
import com.mercado.backend.catalog.repository.SkuRepository;
import com.mercado.backend.support.FakeCatalogTestSupport;
import com.mercado.backend.support.FakeProductCatalogProvider;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

/** Brands that label reading may recognize: only those of products a shopper can select. */
class CatalogBrandsFlowTest extends FakeCatalogTestSupport {
  @Autowired CatalogQueryService catalogQueries;
  @Autowired SkuRepository skus;
  @Autowired TransactionTemplate transactions;
  @Autowired JdbcClient jdbc;

  @Test
  void listsBrandsOfActiveVerifiedProductsOnly() {
    TestUser user = registerUser();
    String suffix = Long.toString(System.nanoTime());
    lookUp(user, "Vitarella " + suffix);
    String retired = lookUp(user, "Retirada " + suffix);
    transactions.executeWithoutResult(
        status -> skus.findById(UUID.fromString(retired)).orElseThrow().deactivate(Instant.now()));
    insertUnverifiedProduct("Rascunho " + suffix);

    assertThat(catalogQueries.activeBrands())
        .contains("Vitarella " + suffix)
        .doesNotContain("Retirada " + suffix, "Rascunho " + suffix)
        .doesNotHaveDuplicates();
  }

  private String lookUp(TestUser user, String brand) {
    String barcode =
        externalProduct(FakeProductCatalogProvider.FOOD, "Biscoito", brand, "200", "G", null);
    return get("/api/catalog/lookup?barcode=" + barcode, user).string("sku.id");
  }

  private void insertUnverifiedProduct(String brand) {
    UUID product = UUID.randomUUID();
    jdbc.sql(
            "INSERT INTO products (id, name, brand, created_at, updated_at) "
                + "VALUES (:id, 'Biscoito', :brand, now(), now())")
        .param("id", product)
        .param("brand", brand)
        .update();
    jdbc.sql(
            "INSERT INTO skus (id, product_id, selling_mode, catalog_status, active, created_at, "
                + "updated_at) VALUES (:id, :product, 'UNIT', 'PROVISIONAL', true, now(), now())")
        .param("id", UUID.randomUUID())
        .param("product", product)
        .update();
  }
}
