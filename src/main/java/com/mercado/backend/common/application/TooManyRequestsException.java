package com.mercado.backend.common.application;

public class TooManyRequestsException extends ApplicationException {
  public TooManyRequestsException(String code, String title, String detail) {
    super(code, title, detail);
  }
}
