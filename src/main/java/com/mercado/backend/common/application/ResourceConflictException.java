package com.mercado.backend.common.application;

public class ResourceConflictException extends ApplicationException {
  public ResourceConflictException(String code, String title, String detail) {
    super(code, title, detail);
  }
}
