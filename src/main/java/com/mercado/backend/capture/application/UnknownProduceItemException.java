package com.mercado.backend.capture.application;

import com.mercado.backend.common.application.InvalidOperationException;

public class UnknownProduceItemException extends InvalidOperationException {
  public UnknownProduceItemException() {
    super(
        "UNKNOWN_PRODUCE_ITEM",
        "Unknown produce item",
        "No active produce item has this slug. GET /api/capture/produce lists them.");
  }
}
