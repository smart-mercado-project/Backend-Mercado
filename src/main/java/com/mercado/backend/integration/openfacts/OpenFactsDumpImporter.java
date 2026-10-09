package com.mercado.backend.integration.openfacts;

import com.mercado.backend.catalog.application.ExternalCatalogSourceRegistrar;
import com.mercado.backend.catalog.application.ExternalProductIngestionService;
import com.mercado.backend.catalog.application.port.ExternalProduct;
import com.mercado.backend.catalog.model.Gtin;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.zip.GZIPInputStream;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Imports products from an Open Food Facts JSONL dump (plain or gzip), keeping only products sold
 * in the configured country and with a valid global barcode. Runs only with the {@code import}
 * profile and stores products exactly as on-demand lookups do.
 */
@Slf4j
@Component
@Profile("import")
public class OpenFactsDumpImporter implements ApplicationRunner {
  private final OpenFactsProperties properties;
  private final ExternalProductIngestionService ingestion;
  private final ExternalCatalogSourceRegistrar registrar;
  private final OpenFactsProductMapper mapper;
  private final JsonMapper json;
  private final ConfigurableApplicationContext context;

  public OpenFactsDumpImporter(
      OpenFactsProperties properties,
      ExternalProductIngestionService ingestion,
      ExternalCatalogSourceRegistrar registrar,
      JsonMapper json,
      ConfigurableApplicationContext context) {
    this.context = context;
    this.properties = properties;
    this.ingestion = ingestion;
    this.registrar = registrar;
    this.json = json;
    this.mapper = new OpenFactsProductMapper(OpenFactsCategoryMap.load(), json);
  }

  @Override
  public void run(ApplicationArguments args) throws IOException {
    String file = properties.importer().file();
    if (file == null || file.isBlank()) {
      throw new IllegalStateException("Set app.catalog.open-facts.importer.file to the dump path");
    }
    registrar.register(OpenFactsCatalogProvider.sources(properties));
    ImportSummary summary = importFile(Path.of(file));
    log.info(
        "Open Facts import finished: {} lines, {} imported, {} skipped, {} failed",
        summary.lines(),
        summary.imported(),
        summary.skipped(),
        summary.failed());
    // The import is a one-off command: stop the application instead of serving requests.
    System.exit(SpringApplication.exit(context, () -> 0));
  }

  /**
   * Imports every eligible line of the file; one bad line never stops the import. The Open Facts
   * sources must be registered first, as {@link #run} does.
   */
  public ImportSummary importFile(Path path) throws IOException {
    String sourceCode = properties.databases().getFirst().code();
    String countryTag = properties.importer().countryTag();
    long lines = 0;
    long imported = 0;
    long skipped = 0;
    long failed = 0;
    try (BufferedReader reader = open(path)) {
      String line;
      while ((line = reader.readLine()) != null) {
        if (line.isBlank()) {
          continue;
        }
        lines++;
        try {
          Optional<ExternalProduct> product =
              eligibleProduct(json.readTree(line), sourceCode, countryTag);
          if (product.isEmpty()) {
            skipped++;
            continue;
          }
          ingestion.ingest(product.get());
          imported++;
        } catch (RuntimeException exception) {
          failed++;
          log.debug("Skipping dump line {}: {}", lines, exception.toString());
        }
      }
    }
    return new ImportSummary(lines, imported, skipped, failed);
  }

  private Optional<ExternalProduct> eligibleProduct(
      JsonNode product, String sourceCode, String countryTag) {
    boolean soldInCountry = false;
    for (JsonNode tag : product.path("countries_tags")) {
      soldInCountry |= countryTag.equalsIgnoreCase(tag.asString());
    }
    if (!soldInCountry) {
      return Optional.empty();
    }
    Gtin gtin;
    try {
      gtin = Gtin.parse(product.path("code").asString());
    } catch (IllegalArgumentException invalidCode) {
      return Optional.empty();
    }
    return mapper.map(sourceCode, gtin, product);
  }

  private static BufferedReader open(Path path) throws IOException {
    InputStream input = Files.newInputStream(path);
    if (path.getFileName().toString().endsWith(".gz")) {
      input = new GZIPInputStream(input, 1 << 16);
    }
    return new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8));
  }

  public record ImportSummary(long lines, long imported, long skipped, long failed) {}
}
