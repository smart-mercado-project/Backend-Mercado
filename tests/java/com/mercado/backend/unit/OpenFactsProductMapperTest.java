package com.mercado.backend.unit;

import static org.assertj.core.api.Assertions.assertThat;

import com.mercado.backend.catalog.application.port.ExternalProduct;
import com.mercado.backend.catalog.model.Gtin;
import com.mercado.backend.integration.openfacts.OpenFactsCategoryMap;
import com.mercado.backend.integration.openfacts.OpenFactsProductMapper;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Runs against responses recorded from the real Open Facts databases. */
class OpenFactsProductMapperTest {
  private final JsonMapper json = JsonMapper.builder().build();
  private final OpenFactsProductMapper mapper =
      new OpenFactsProductMapper(OpenFactsCategoryMap.load(), json);

  @Test
  void coffeePackageWithCategoryAndPortugueseName() throws IOException {
    ExternalProduct coffee = map("coffee-pilao-500g", "open-food-facts").orElseThrow();

    assertThat(coffee.name()).isEqualTo("Café Torrado E Moído Tradicional Pilão Pacote 500g");
    assertThat(coffee.brand()).isEqualTo("PILAO");
    assertThat(coffee.packageQuantity()).isEqualByComparingTo("500");
    assertThat(coffee.packageUnitCode()).isEqualTo("G");
    assertThat(coffee.categorySlug()).isEqualTo("pantry-coffee-and-tea");
    assertThat(coffee.sourceCode()).isEqualTo("open-food-facts");
    assertThat(coffee.sourceModifiedAt()).isAfter(Instant.parse("2020-01-01T00:00:00Z"));
    assertThat(coffee.imageUrl()).startsWith("https://images.openfoodfacts.org/");
  }

  @Test
  void firstBrandAndMostSpecificCategoryWin() throws IOException {
    ExternalProduct milk = map("condensed-milk-moca", "open-food-facts").orElseThrow();

    assertThat(milk.brand()).isEqualTo("Nestlé");
    assertThat(milk.categorySlug()).isEqualTo("dairy-and-deli-milk");
    assertThat(milk.packageQuantity()).isEqualByComparingTo("395");
  }

  @Test
  void unmappedCategoryStaysEmptyAndVolumeIsKept() throws IOException {
    ExternalProduct soda = map("coca-cola-2l", "open-food-facts").orElseThrow();

    assertThat(soda.categorySlug()).isNull();
    assertThat(soda.packageQuantity()).isEqualByComparingTo("2000");
    assertThat(soda.packageUnitCode()).isEqualTo("ML");
  }

  @Test
  void householdBeautyAndPetDatabasesMapToTheirAisles() throws IOException {
    assertThat(map("detergent-limpol", "open-products-facts").orElseThrow().categorySlug())
        .isEqualTo("cleaning-kitchen");
    assertThat(map("cat-food-bionatural", "open-pet-food-facts").orElseThrow().categorySlug())
        .isEqualTo("pet-cats");
    ExternalProduct shampoo = map("shampoo-herbal-essences", "open-beauty-facts").orElseThrow();
    assertThat(shampoo.categorySlug()).isEqualTo("personal-care-hair-care");
  }

  @Test
  void quantityWithoutUnitIsDiscarded() throws IOException {
    ExternalProduct shampoo = map("shampoo-herbal-essences", "open-beauty-facts").orElseThrow();

    assertThat(shampoo.packageQuantity()).isNull();
    assertThat(shampoo.packageUnitCode()).isNull();
  }

  @Test
  void evidenceKeepsOnlyRequestedFieldsAndNeverAPrice() throws IOException {
    JsonNode product = fixture("coffee-pilao-500g").path("product");
    ((tools.jackson.databind.node.ObjectNode) product).put("price", "9.99");
    ExternalProduct coffee =
        mapper.map("open-food-facts", Gtin.parse("7896089012019"), product).orElseThrow();

    assertThat(coffee.rawPayload()).contains("product_name").doesNotContain("price");
  }

  @Test
  void centilitresAndMilligramsAreNormalized() {
    assertThat(
            quantityOf(
                "{\"product_name\":\"x\",\"product_quantity\":35,\"product_quantity_unit\":\"cl\"}"))
        .isEqualTo("350 ML");
    assertThat(
            quantityOf(
                "{\"product_name\":\"x\",\"product_quantity\":\"500\",\"product_quantity_unit\":\"mg\"}"))
        .isEqualTo("0.5 G");
    assertThat(
            quantityOf(
                "{\"product_name\":\"x\",\"product_quantity\":12,\"product_quantity_unit\":\"oz\"}"))
        .isEqualTo("none");
  }

  @Test
  void recordWithoutAnyNameIsNotUsable() {
    JsonNode product = json.readTree("{\"product_name\":\"  \",\"brands\":\"X\"}");
    assertThat(mapper.map("open-food-facts", Gtin.parse("7891000100103"), product)).isEmpty();
  }

  private String quantityOf(String productJson) {
    ExternalProduct product =
        mapper
            .map("open-food-facts", Gtin.parse("7891000100103"), json.readTree(productJson))
            .orElseThrow();
    return product.packageQuantity() == null
        ? "none"
        : product.packageQuantity().toPlainString() + " " + product.packageUnitCode();
  }

  private Optional<ExternalProduct> map(String fixture, String source) throws IOException {
    JsonNode root = fixture(fixture);
    return mapper.map(source, Gtin.parse(root.path("code").asString()), root.path("product"));
  }

  private JsonNode fixture(String name) throws IOException {
    try (InputStream input = getClass().getResourceAsStream("/openfacts/" + name + ".json")) {
      return json.readTree(input);
    }
  }
}
