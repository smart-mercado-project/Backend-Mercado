package com.mercado.backend.capture.application;

import com.mercado.backend.common.application.InvalidOperationException;

public class InvalidLabelImageException extends InvalidOperationException {
  public InvalidLabelImageException() {
    super(
        "INVALID_LABEL_IMAGE",
        "Invalid label image",
        "The label image must be base64-encoded data.");
  }
}
