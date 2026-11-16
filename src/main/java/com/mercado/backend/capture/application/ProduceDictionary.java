package com.mercado.backend.capture.application;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * The produce list as a sign matcher. It is loaded when the application is ready and reloaded every
 * ten minutes in the background, so a reading never waits for it.
 */
@Slf4j
@Component
public class ProduceDictionary {
  private final ProduceCatalogService produce;
  private final AbbreviationDictionary abbreviations = AbbreviationDictionary.load();
  private volatile ProduceMatcher matcher;

  public ProduceDictionary(ProduceCatalogService produce) {
    this.produce = produce;
  }

  public ProduceMatcher current() {
    ProduceMatcher loaded = matcher;
    return loaded != null ? loaded : reload();
  }

  @EventListener(ApplicationReadyEvent.class)
  @Scheduled(fixedDelayString = "PT10M", initialDelayString = "PT10M")
  void refresh() {
    try {
      reload();
    } catch (RuntimeException failure) {
      // The list in use stays; the next refresh, or the first reading, tries again.
      log.warn("Produce list reload failed: {}", failure.toString());
    }
  }

  private ProduceMatcher reload() {
    ProduceMatcher loaded = new ProduceMatcher(produce.list(), abbreviations);
    matcher = loaded;
    return loaded;
  }
}
