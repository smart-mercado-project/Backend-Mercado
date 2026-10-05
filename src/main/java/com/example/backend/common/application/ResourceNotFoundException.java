package com.example.backend.common.application;

public class ResourceNotFoundException extends ApplicationException {
  public ResourceNotFoundException(String code, String title, String detail) {
    super(code, title, detail);
  }
}
