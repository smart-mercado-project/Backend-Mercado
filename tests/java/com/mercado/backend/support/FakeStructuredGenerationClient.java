package com.mercado.backend.support;

import com.mercado.backend.capture.application.port.InterpreterUnavailableException;
import com.mercado.backend.integration.llm.LlmUsage;
import com.mercado.backend.integration.llm.StructuredGenerationClient;
import com.mercado.backend.integration.llm.StructuredRequest;
import com.mercado.backend.integration.llm.StructuredResult;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A programmable language model. Each test keys its answer by a marker that appears in the OCR text
 * it sends, so tests sharing the application context do not see each other's answers.
 */
public class FakeStructuredGenerationClient implements StructuredGenerationClient {
  public static final String MODEL_ID = "fake/test-model";

  private final Map<String, Object> answers = new ConcurrentHashMap<>();
  private final Map<String, StructuredRequest> requests = new ConcurrentHashMap<>();

  /** Answers requests whose text contains {@code marker} with {@code json}. */
  public void answer(String marker, String json) {
    answers.put(marker, json);
  }

  /** Fails requests whose text contains {@code marker}. */
  public void fail(String marker, InterpreterUnavailableException.Reason reason) {
    answers.put(marker, reason);
  }

  public StructuredRequest lastRequest(String marker) {
    return requests.get(marker);
  }

  @Override
  public String modelId() {
    return MODEL_ID;
  }

  @Override
  public StructuredResult generate(StructuredRequest request) {
    for (Map.Entry<String, Object> answer : answers.entrySet()) {
      if (request.userText().contains(answer.getKey())) {
        requests.put(answer.getKey(), request);
        if (answer.getValue() instanceof InterpreterUnavailableException.Reason reason) {
          throw new InterpreterUnavailableException(reason, "Simulated " + reason);
        }
        return new StructuredResult((String) answer.getValue(), new LlmUsage(900, 120, 0));
      }
    }
    throw new InterpreterUnavailableException(
        InterpreterUnavailableException.Reason.HTTP_ERROR, "No simulated answer");
  }
}
