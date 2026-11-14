package com.mercado.backend.integration.llm;

import com.mercado.backend.capture.application.LabelKind;
import com.mercado.backend.capture.application.TextLine;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The provider-neutral label prompt: a versioned system instruction, the JSON schema of the answer,
 * and the OCR lines formatted as {@code index | relative height | text}.
 */
public final class LabelPrompt {
  /** Bumped whenever the instruction or the schema changes. */
  public static final String VERSION = "llm-label-2";

  static final String INSTRUCTION = "capture/llm/label-v2.md";
  static final String SCHEMA = "capture/llm/label-v2.schema.json";

  private final String instruction;
  private final JsonNode schema;

  public LabelPrompt(JsonMapper json) {
    this.instruction = read(INSTRUCTION);
    this.schema = json.readTree(read(SCHEMA));
  }

  public String instruction() {
    return instruction;
  }

  public JsonNode schema() {
    return schema;
  }

  /** The user turn: the kind ({@code AUTO} when null) and every OCR line in reading order. */
  public String userText(LabelKind kind, List<TextLine> lines) {
    StringBuilder text =
        new StringBuilder("kind: ")
            .append(kind == null ? "AUTO" : kind.name())
            .append("\nOCR lines (index | relative height | text):\n");
    for (TextLine line : lines) {
      text.append(line.index())
          .append(" | ")
          .append(String.format(Locale.ROOT, "%.2f", line.relHeight()))
          .append(" | ")
          .append(line.raw())
          .append('\n');
    }
    return text.toString();
  }

  private static String read(String resource) {
    try (InputStream stream = LabelPrompt.class.getClassLoader().getResourceAsStream(resource)) {
      if (stream == null) {
        throw new IllegalStateException("Missing " + resource);
      }
      return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
    } catch (IOException exception) {
      throw new UncheckedIOException(exception);
    }
  }
}
