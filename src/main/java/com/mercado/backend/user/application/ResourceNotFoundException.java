package com.mercado.backend.user.application;

import com.mercado.backend.common.application.ResourceConflictException;

public class ResourceNotFoundException extends ResourceConflictException {
  public ResourceNotFoundException(String message) {
    super(
        "RESOURCE_NOT_FOUND",
        "Resource not found",
        message);
  }
}
