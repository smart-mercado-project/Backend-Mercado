package com.example.backend.user.application;

import com.mercado.backend.common.application.ResourceConflictException;

public class EmailAlreadyExistsException extends ResourceConflictException {
  public EmailAlreadyExistsException(String email) {
    super(
        "EMAIL_ALREADY_EXISTS",
        "Email already exists",
        "A user already exists with email: " + email);
  }
}
