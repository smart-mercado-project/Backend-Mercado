package com.mercado.backend.common.application;

public class MailDeliveryException extends ApplicationException {
  public MailDeliveryException(Throwable cause) {
    super(
        "MAIL_DELIVERY_FAILED",
        "Email delivery failed",
        "The verification email could not be sent. Try again later.");
    initCause(cause);
  }
}
