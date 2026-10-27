package com.mercado.backend.integration.gemini;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Gemini settings for the {@code llm} label interpreter. The key is checked when the client starts,
 * not here, so environments that never enable Gemini need no key.
 *
 * @param thinkingLevel Gemini 3 reasoning depth; {@code minimal} keeps cost and latency low
 * @param mediaResolution image token budget; Gemini 3 defaults to the costly HIGH when unset
 */
@ConfigurationProperties("app.capture.llm.gemini")
public record GeminiProperties(
    String apiKey, String model, String baseUrl, String thinkingLevel, String mediaResolution) {
  public GeminiProperties {
    if (model == null || model.isBlank()) {
      model = "gemini-3.5-flash-lite";
    }
    if (baseUrl == null || baseUrl.isBlank()) {
      baseUrl = "https://generativelanguage.googleapis.com";
    }
    if (thinkingLevel == null || thinkingLevel.isBlank()) {
      thinkingLevel = "minimal";
    }
    if (mediaResolution == null || mediaResolution.isBlank()) {
      mediaResolution = "MEDIA_RESOLUTION_MEDIUM";
    }
  }
}
