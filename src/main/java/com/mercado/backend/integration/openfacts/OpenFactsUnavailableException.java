package com.mercado.backend.integration.openfacts;

/** An Open Facts database could not answer: timeout, rate limit, or server error. */
class OpenFactsUnavailableException extends RuntimeException {
  OpenFactsUnavailableException(String message, Throwable cause) {
    super(message, cause);
  }
}
