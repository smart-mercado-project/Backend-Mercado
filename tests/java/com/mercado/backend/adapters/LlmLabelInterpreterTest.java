package com.mercado.backend.adapters;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.mercado.backend.capture.application.LabelImage;
import com.mercado.backend.capture.application.LabelKind;
import com.mercado.backend.capture.application.LabelText;
import com.mercado.backend.capture.application.RawLine;
import com.mercado.backend.capture.application.port.InterpretedLabel;
import com.mercado.backend.capture.application.port.InterpreterUnavailableException;
import com.mercado.backend.integration.llm.LlmLabelInterpreter;
import com.mercado.backend.integration.llm.LlmProperties;
import com.mercado.backend.integration.llm.LlmUsage;
import com.mercado.backend.integration.llm.StructuredGenerationClient;
import com.mercado.backend.integration.llm.StructuredRequest;
import com.mercado.backend.integration.llm.StructuredResult;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** The provider-neutral layer: what it sends to a provider and how it reads the answer. */
class LlmLabelInterpreterTest {
  private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
  private StructuredRequest sent;
  private Object answer = "{\"notALabel\":false,\"prices\":[],\"multibuy\":false}";

  private final StructuredGenerationClient client =
      new StructuredGenerationClient() {
        @Override
        public String modelId() {
          return "fake/model-1";
        }

        @Override
        public StructuredResult generate(StructuredRequest request) {
          sent = request;
          if (answer instanceof InterpreterUnavailableException failure) {
            throw failure;
          }
          return new StructuredResult((String) answer, new LlmUsage(812, 95, null));
        }
      };

  private final LlmLabelInterpreter interpreter =
      new LlmLabelInterpreter(
          client,
          new LlmProperties("fake", Duration.ofSeconds(3), 400),
          JsonMapper.builder().build(),
          meters);

  @Test
  void sendsTheInstructionSchemaLinesAndImage() {
    LabelImage image = new LabelImage("image/jpeg", new byte[] {1, 2, 3});

    interpreter.interpret(
        LabelKind.PRODUCE_SIGN,
        LabelText.normalize(
            List.of(
                new RawLine("Banana Prata", 0, 0, 200, 20), new RawLine("5,99", 0, 30, 100, 50))),
        Optional.of(image));

    assertThat(interpreter.version()).isEqualTo("llm-label-1@fake/model-1");
    assertThat(sent.systemInstruction()).contains("PRODUCE_SIGN", "notALabel");
    assertThat(sent.userText())
        .isEqualTo(
            "kind: PRODUCE_SIGN\nOCR lines (index | relative height | text):\n"
                + "0 | 0.40 | Banana Prata\n1 | 1.00 | 5,99\n");
    assertThat(sent.image()).isSameAs(image);
    assertThat(sent.schema().path("properties").has("prices")).isTrue();
    assertThat(sent.maxOutputTokens()).isEqualTo(400);
    assertThat(sent.timeout()).isEqualTo(Duration.ofSeconds(3));
    assertThat(meters.find("capture.model.tokens").tag("type", "input").summary().totalAmount())
        .isEqualTo(812);
  }

  @Test
  void readsTheAnswerAndPropagatesProviderFailures() {
    answer =
        "{\"notALabel\":false,\"prices\":[{\"amount\":\"5.99\",\"type\":\"REGULAR\"}],"
            + "\"multibuy\":false}";
    InterpretedLabel label =
        interpreter.interpret(LabelKind.PRODUCE_SIGN, List.of(), Optional.empty());

    assertThat(label.prices())
        .singleElement()
        .extracting(InterpretedLabel.Price::amount)
        .isEqualTo(new java.math.BigDecimal("5.99"));
    assertThat(sent.image()).isNull();

    answer =
        new InterpreterUnavailableException(
            InterpreterUnavailableException.Reason.TIMEOUT, "simulated");
    assertThatThrownBy(
            () -> interpreter.interpret(LabelKind.SHELF_LABEL, List.of(), Optional.empty()))
        .isSameAs(answer);
  }
}
