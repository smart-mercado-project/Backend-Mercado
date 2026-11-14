package com.mercado.backend.capture.application;

import com.mercado.backend.catalog.application.CatalogQueryService;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Brands label reading recognizes: a curated list plus the brands of selectable catalog products.
 * The catalog grows with every external lookup, so the list is reloaded every hour, in the
 * background: it is loaded when the application is ready, and a reading never waits for it.
 */
@Slf4j
@Component
public class BrandDictionary {
  static final String RESOURCE = "capture/brands.txt";

  private final CatalogQueryService catalog;
  private final List<String> curated;
  private volatile Brands brands;

  public BrandDictionary(CatalogQueryService catalog) {
    this.catalog = catalog;
    this.curated = loadCurated();
  }

  public Brands current() {
    Brands loaded = brands;
    return loaded != null ? loaded : reload();
  }

  @EventListener(ApplicationReadyEvent.class)
  @Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT1H")
  void refresh() {
    try {
      reload();
    } catch (RuntimeException failure) {
      // The brands in use stay; the next refresh, or the first reading, tries again.
      log.warn("Brand list reload failed: {}", failure.toString());
    }
  }

  private Brands reload() {
    List<String> names = new ArrayList<>(curated);
    names.addAll(catalog.activeBrands());
    Brands loaded = Brands.of(names);
    brands = loaded;
    return loaded;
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
