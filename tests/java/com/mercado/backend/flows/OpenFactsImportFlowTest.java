package com.mercado.backend.flows;

import static org.assertj.core.api.Assertions.assertThat;

import com.mercado.backend.catalog.application.ExternalCatalogSourceRegistrar;
import com.mercado.backend.catalog.application.ExternalProductIngestionService;
import com.mercado.backend.integration.openfacts.OpenFactsDumpImporter;
import com.mercado.backend.integration.openfacts.OpenFactsProperties;
import com.mercado.backend.support.IntegrationTestSupport;
import com.mercado.backend.support.TestGtins;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.GZIPOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ConfigurableApplicationContext;
import tools.jackson.databind.json.JsonMapper;

/** D9: a Brazilian subset of the Open Food Facts dump feeds the local catalog. */
class OpenFactsImportFlowTest extends IntegrationTestSupport {
  @Autowired OpenFactsProperties properties;
  @Autowired ExternalProductIngestionService ingestion;
  @Autowired ExternalCatalogSourceRegistrar registrar;
  @Autowired JsonMapper json;
  @Autowired ConfigurableApplicationContext context;

  @TempDir Path directory;

  @Test
  void importsOnlyBrazilianProductsWithGlobalBarcodesAndIsRepeatable() throws IOException {
    String brazilian = TestGtins.next();
    String french = TestGtins.next();
    Path dump = directory.resolve("products.jsonl.gz");
    write(
        dump,
        List.of(
            product(brazilian, "Feijão Carioca", "Kicaldo", "en:brazil", "en:common-beans"),
            product(french, "Haricots", "Bonduelle", "en:france", "en:common-beans"),
            product("2001234567893", "Pão da casa", "Padaria", "en:brazil", "en:breads"),
            "{not json"));
    OpenFactsDumpImporter importer =
        new OpenFactsDumpImporter(properties, ingestion, registrar, json, context);
    registrar.register(
        List.of(
            new com.mercado.backend.catalog.application.port.ExternalCatalogSourceInfo(
                "open-food-facts",
                "Open Food Facts",
                "ODbL 1.0",
                null,
                "https://world.openfoodfacts.org")));

    OpenFactsDumpImporter.ImportSummary summary = importer.importFile(dump);

    assertThat(summary).isEqualTo(new OpenFactsDumpImporter.ImportSummary(4, 1, 2, 1));
    TestUser user = registerUser();
    Json found = get("/api/catalog/lookup?barcode=" + brazilian, user);
    assertThat(found.string("sku.name")).isEqualTo("Feijão Carioca");
    assertThat(found.string("sku.category.slug")).isEqualTo("pantry-rice-and-beans");
    assertThat(found.string("sku.source.displayName")).isEqualTo("Open Food Facts");
    assertThat(get("/api/catalog/lookup?barcode=" + french, user).at("found")).isEqualTo(false);

    assertThat(importer.importFile(dump).imported()).as("re-import updates in place").isEqualTo(1);
    assertThat(get("/api/catalog/skus?q=" + brazilian, user).list("items")).hasSize(1);
  }

  private static String product(
      String code, String name, String brand, String country, String category) {
    return """
        {"code":"%s","product_name_pt":"%s","brands":"%s","countries_tags":["%s"],\
        "categories_tags":["en:plant-based-foods","%s"],"product_quantity":1,\
        "product_quantity_unit":"kg","nutriments":{"energy":1}}"""
        .formatted(code, name, brand, country, category);
  }

  private static void write(Path file, List<String> lines) throws IOException {
    try (OutputStream output = new GZIPOutputStream(Files.newOutputStream(file))) {
      output.write(String.join("\n", lines).getBytes(StandardCharsets.UTF_8));
    }
  }
}
