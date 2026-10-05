package com.example.backend.common.application;

public class InvalidOperationException extends ApplicationException {
  public InvalidOperationException(String code, String title, String detail) {
    super(code, title, detail);
  }
}
