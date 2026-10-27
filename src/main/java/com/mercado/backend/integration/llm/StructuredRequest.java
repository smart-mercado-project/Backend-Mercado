package com.mercado.backend.integration.llm;

import com.mercado.backend.capture.application.LabelImage;
import java.time.Duration;
import tools.jackson.databind.JsonNode;

/**
 * A provider-neutral structured-generation request.
 *
 * @param image optional; null sends text only
 * @param schema a plain JSON Schema (types, enum, required, maxItems) every provider accepts
 */
public record StructuredRequest(
    String systemInstruction,
    String userText,
    LabelImage image,
    JsonNode schema,
    int maxOutputTokens,
    Duration timeout) {}
