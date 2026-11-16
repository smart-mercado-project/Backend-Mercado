package com.mercado.backend.capture.application.port;

/** The model store could not provide a download link. Messages carry no credential. */
public class ModelFilesUnavailableException extends RuntimeException {
  public ModelFilesUnavailableException(String message) {
    super(message);
  }

  public ModelFilesUnavailableException(String message, Throwable cause) {
    super(message, cause);
  }
}
