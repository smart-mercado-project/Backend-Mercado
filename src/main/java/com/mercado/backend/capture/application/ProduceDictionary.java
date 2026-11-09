package com.mercado.backend.capture.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.stereotype.Component;

/** The produce list as a sign matcher, reloaded at most every ten minutes. */
@Component
public class ProduceDictionary {
  private static final Duration REFRESH = Duration.ofMinutes(10);

  private final ProduceCatalogService produce;
  private final Clock clock;
  private final AbbreviationDictionary abbreviations = AbbreviationDictionary.load();
  private volatile ProduceMatcher matcher;
  private volatile Instant loadedAt;

  public ProduceDictionary(ProduceCatalogService produce, Clock clock) {
    this.produce = produce;
    this.clock = clock;
  }

  public ProduceMatcher current() {
    Instant now = Instant.now(clock);
    if (matcher == null || loadedAt.plus(REFRESH).isBefore(now)) {
      matcher = new ProduceMatcher(produce.list(), abbreviations);
      loadedAt = now;
    }
    return matcher;
  }
}
