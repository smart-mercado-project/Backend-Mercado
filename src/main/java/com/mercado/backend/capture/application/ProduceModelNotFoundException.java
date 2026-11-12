package com.mercado.backend.capture.application;

import com.mercado.backend.common.application.ResourceNotFoundException;

public class ProduceModelNotFoundException extends ResourceNotFoundException {
  public ProduceModelNotFoundException() {
    super(
        "PRODUCE_MODEL_NOT_FOUND",
        "Produce model not found",
        "Only the active produce model can be downloaded. GET /api/capture/models/produce names it.");
  }
}
