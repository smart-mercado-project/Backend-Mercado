package com.mercado.backend.capture.application;

import com.mercado.backend.common.application.ServiceUnavailableException;

public class ProduceModelUnavailableException extends ServiceUnavailableException {
  public ProduceModelUnavailableException(Throwable cause) {
    super(
        "PRODUCE_MODEL_UNAVAILABLE",
        "Produce model download unavailable",
        "The produce model cannot be downloaded right now. Keep the model in use and try later.");
    initCause(cause);
  }
}
