package com.mercado.backend.flows;

import static org.assertj.core.api.Assertions.assertThat;

import com.mercado.backend.capture.application.port.LabelInterpreter;
import com.mercado.backend.integration.gemini.GeminiStructuredClient;
import com.mercado.backend.integration.llm.StructuredGenerationClient;
import com.mercado.backend.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

/** The production configuration: the llm interpreter backed by the Gemini client. */
@TestPropertySource(
    properties = {
      "app.capture.interpreter=llm",
      "app.capture.llm.provider=gemini",
      "app.capture.llm.gemini.api-key=test-key"
    })
class GeminiWiringFlowTest extends IntegrationTestSupport {
  @Autowired LabelInterpreter interpreter;
  @Autowired StructuredGenerationClient client;

  @Test
  void theLlmInterpreterUsesGemini() {
    assertThat(client).isInstanceOf(GeminiStructuredClient.class);
    assertThat(interpreter.version()).isEqualTo("llm-label-2@gemini/gemini-3.5-flash-lite");
  }
}
