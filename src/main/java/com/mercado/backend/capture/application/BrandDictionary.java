package com.mercado.backend.capture.application;

import com.mercado.backend.catalog.application.CatalogQueryService;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Brands label reading recognizes: a curated list plus the brands of selectable catalog products,
 * reloaded at most once an hour because the catalog grows with every external lookup.
 */
@Component
public class BrandDictionary {
  static final String RESOURCE = "capture/brands.txt";
  private static final Duration REFRESH = Duration.ofHours(1);

  private final CatalogQueryService catalog;
  private final Clock clock;
  private final List<String> curated;
  private volatile Brands brands;
  private volatile Instant loadedAt;

  public BrandDictionary(CatalogQueryService catalog, Clock clock) {
    this.catalog = catalog;
    this.clock = clock;
    this.curated = loadCurated();
  }

  public Brands current() {
    Instant now = Instant.now(clock);
    if (brands == null || loadedAt.plus(REFRESH).isBefore(now)) {
      List<String> names = new ArrayList<>(curated);
      names.addAll(catalog.activeBrands());
      brands = Brands.of(names);
      loadedAt = now;
    }
    return brands;
  }

  static List<String> loadCurated() {
    try (InputStream stream =
        BrandDictionary.class.getClassLoader().getResourceAsStream(RESOURCE)) {
      if (stream == null) {
        throw new IllegalStateException("Missing " + RESOURCE);
      }
      List<String> names = new ArrayList<>();
      BufferedReader reader =
          new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
      for (String line = reader.readLine(); line != null; line = reader.readLine()) {
        if (!line.isBlank() && !line.startsWith("#")) {
          names.add(line.strip());
        }
      }
      return List.copyOf(names);
    } catch (IOException exception) {
      throw new UncheckedIOException(exception);
    }
  }
}
