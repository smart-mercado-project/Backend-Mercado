package com.mercado.backend.integration.llm;

import com.mercado.backend.capture.application.LabelImage;
import com.mercado.backend.capture.application.LabelKind;
import com.mercado.backend.capture.application.TextLine;
import com.mercado.backend.capture.application.port.InterpretedLabel;
import com.mercado.backend.capture.application.port.LabelInterpreter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import java.util.Optional;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads labels with whichever language-model provider is configured. Everything here is
 * provider-neutral: the prompt, the schema and the reading of the answer.
 */
@Component("modelLabelInterpreter")
@ConditionalOnProperty(name = "app.capture.interpreter", havingValue = "llm")
public class LlmLabelInterpreter implements LabelInterpreter {
  private final StructuredGenerationClient client;
  private final LlmProperties properties;
  private final LabelPrompt prompt;
  private final LabelJsonMapper mapper;
  private final MeterRegistry meters;

  public LlmLabelInterpreter(
      StructuredGenerationClient client,
      LlmProperties properties,
      JsonMapper json,
      MeterRegistry meters) {
    this.client = client;
    this.properties = properties;
    this.prompt = new LabelPrompt(json);
    this.mapper = new LabelJsonMapper(json);
    this.meters = meters;
  }

  @Override
  public String version() {
    return LabelPrompt.VERSION + "@" + client.modelId();
  }

  @Override
  public InterpretedLabel interpret(
      LabelKind kind, List<TextLine> lines, Optional<LabelImage> image) {
    StructuredResult result =
        client.generate(
            new StructuredRequest(
                prompt.instruction(),
                prompt.userText(kind, lines),
                image.orElse(null),
                prompt.schema(),
                properties.maxOutputTokens(),
                properties.timeout()));
    record(result.usage());
    return mapper.read(result.json());
  }

  private void record(LlmUsage usage) {
    if (usage == null) {
      return;
    }
    tokens("input", usage.inputTokens());
    tokens("output", usage.outputTokens());
    tokens("thinking", usage.thinkingTokens());
  }

  private void tokens(String type, Integer count) {
    if (count != null) {
      DistributionSummary.builder("capture.model.tokens")
          .tag("model", client.modelId())
          .tag("type", type)
          .register(meters)
          .record(count);
    }
  }
}
