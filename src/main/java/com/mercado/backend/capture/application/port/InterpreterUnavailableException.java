package com.mercado.backend.capture.application.port;

import java.time.Duration;

/**
 * The interpreter could not produce a usable reading. It never reaches the client: label reading
 * falls back to the rules. Messages carry no label content.
 */
public class InterpreterUnavailableException extends RuntimeException {
  public enum Reason {
    TIMEOUT,
    RATE_LIMITED,
    TRANSPORT,
    HTTP_ERROR,
    INVALID_OUTPUT,
    BLOCKED
  }

  private final Reason reason;
  private final Duration retryAfter;

  public InterpreterUnavailableException(Reason reason, String message) {
    this(reason, message, null, null);
  }

  public InterpreterUnavailableException(
      Reason reason, String message, Duration retryAfter, Throwable cause) {
    super(message, cause);
    this.reason = reason;
    this.retryAfter = retryAfter;
  }

  public Reason reason() {
    return reason;
  }

  /** How long the provider asked to wait before the next call; null when it did not say. */
  public Duration retryAfter() {
    return retryAfter;
  }
}
