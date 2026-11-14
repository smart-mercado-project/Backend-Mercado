package com.mercado.backend.integration.llm;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings shared by every provider of the {@code llm} label interpreter. Defaults apply when a
 * value is absent; the provider's own settings (key, model) live under {@code
 * app.capture.llm.<provider>}.
 */
@ConfigurationProperties("app.capture.llm")
public record LlmProperties(String provider, Duration timeout, Integer maxOutputTokens) {
  public LlmProperties {
    if (provider == null || provider.isBlank()) {
      provider = "gemini";
    }
    if (timeout == null || timeout.isNegative() || timeout.isZero()) {
      timeout = Duration.ofMillis(2500);
    }
    if (maxOutputTokens == null || maxOutputTokens <= 0) {
      maxOutputTokens = 512;
    }
  }
}
