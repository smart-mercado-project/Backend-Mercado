package com.mercado.backend.catalog.application.port;

import java.util.List;
import java.util.Optional;

/**
 * Result of one provider lookup.
 *
 * @param product the product found, if any
 * @param sourcesWithoutMatch sources that answered "unknown"; cached as negative answers
 * @param sourcesFailed sources that could not answer; retried after a short delay
 */
public record LookupOutcome(
    Optional<ExternalProduct> product,
    List<String> sourcesWithoutMatch,
    List<String> sourcesFailed) {

  public LookupOutcome {
    sourcesWithoutMatch = List.copyOf(sourcesWithoutMatch);
    sourcesFailed = List.copyOf(sourcesFailed);
  }

  public static LookupOutcome failed(List<String> sources) {
    return new LookupOutcome(Optional.empty(), List.of(), sources);
  }
}
