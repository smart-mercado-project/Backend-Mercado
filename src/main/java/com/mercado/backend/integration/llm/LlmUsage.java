package com.mercado.backend.integration.llm;

/** Token counts reported by the provider; null when it did not report one. */
public record LlmUsage(Integer inputTokens, Integer outputTokens, Integer thinkingTokens) {
  public static final LlmUsage UNKNOWN = new LlmUsage(null, null, null);
}
