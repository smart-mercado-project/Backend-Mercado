package com.mercado.backend.capture.application;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Label reading settings. {@code interpreter} is {@code rules} (deterministic, no external call) or
 * {@code llm} (a language model, with the rules as fallback). The limits only gate the model: a
 * reading over a limit is answered by the rules. {@code catalogLookupTimeout} is how long a reading
 * waits for the catalog product its code names; a slower lookup finishes in the background. With
 * {@code skipModelWhenProductKnown}, the model is not asked when the catalog or the produce list
 * already names the product and the rules found a clear price.
 */
@Validated
@ConfigurationProperties("app.capture")
public record CaptureProperties(
    @NotNull @Pattern(regexp = "rules|llm") @DefaultValue("rules") String interpreter,
    @NotNull @Valid @DefaultValue Limits limits,
    @NotNull @DefaultValue("2s") Duration catalogLookupTimeout,
    @DefaultValue("true") boolean skipModelWhenProductKnown) {

  public record Limits(
      @Positive @DefaultValue("20") int userHourly,
      @Positive @DefaultValue("60") int userDaily,
      @Positive @DefaultValue("400") int globalDaily,
      @Positive @DefaultValue("5") int failureThreshold,
      @NotNull @DefaultValue("60s") Duration openFor) {}
}
