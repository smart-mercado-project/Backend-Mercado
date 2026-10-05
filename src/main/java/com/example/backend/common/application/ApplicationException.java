package com.example.backend.common.application;

public abstract class ApplicationException extends RuntimeException {
  private final String code;
  private final String title;

  protected ApplicationException(String code, String title, String detail) {
    super(detail);
    this.code = code;
    this.title = title;
  }

  public String code() {
    return code;
  }

  public String title() {
    return title;
  }
}
