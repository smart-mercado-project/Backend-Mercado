package com.mercado.backend.common.application;

public class InvalidCredentialsException extends ApplicationException {
  public InvalidCredentialsException(String code, String title, String detail) {
    super(code, title, detail);
  }
}
