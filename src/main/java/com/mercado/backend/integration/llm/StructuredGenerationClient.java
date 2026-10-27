package com.mercado.backend.integration.llm;

import com.mercado.backend.capture.application.port.InterpreterUnavailableException;

/**
 * One language-model provider: sends an instruction, text, an optional image and a JSON schema, and
 * returns the JSON the model generated under that schema. Prompts, schemas and the reading of the
 * JSON are provider-neutral and live in this package; a provider only speaks its own HTTP API.
 */
public interface StructuredGenerationClient {
  /** Provider and model, e.g. {@code gemini/gemini-3.5-flash-lite}; part of the reading version. */
  String modelId();

  /**
   * @throws InterpreterUnavailableException on timeout, quota, transport, HTTP or block failures
   */
  StructuredResult generate(StructuredRequest request);
}
