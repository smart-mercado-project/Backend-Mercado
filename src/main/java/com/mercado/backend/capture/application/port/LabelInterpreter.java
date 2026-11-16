package com.mercado.backend.capture.application.port;

import com.mercado.backend.capture.application.LabelImage;
import com.mercado.backend.capture.application.LabelKind;
import com.mercado.backend.capture.application.TextLine;
import java.util.List;
import java.util.Optional;

/**
 * A label interpreter outside the core, such as a language model. Its reading is untrusted: the
 * core checks every price against the OCR text and grades confidence itself.
 */
public interface LabelInterpreter {
  /**
   * Identifies the interpreter in responses, e.g. {@code llm-label-2@gemini/gemini-3.5-flash-lite}.
   */
  String version();

  /**
   * Reads one label. A null {@code kind} asks the interpreter to also tell whether it is a shelf
   * label or a produce sign ({@link InterpretedLabel#kind()}).
   *
   * @throws InterpreterUnavailableException on timeout, quota, transport, HTTP, block or format
   *     failures; the caller falls back to the rules
   */
  InterpretedLabel interpret(LabelKind kind, List<TextLine> lines, Optional<LabelImage> image);
}
