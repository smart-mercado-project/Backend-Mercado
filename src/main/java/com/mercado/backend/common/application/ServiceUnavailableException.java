package com.mercado.backend.common.application;

/** A dependency the request needs is unavailable; the client may retry later. */
public class ServiceUnavailableException extends ApplicationException {
  public ServiceUnavailableException(String code, String title, String detail) {
    super(code, title, detail);
  }
}
