package com.example.backend.user.application;

import com.mercado.backend.common.application.ResourceConflictException;

public class UsernameAlreadyExistsException extends ResourceConflictException {
  public UsernameAlreadyExistsException(String username) {
    super(
        "USERNAME_ALREADY_EXISTS",
        "Username already exists",
        "A user already exists with username: " + username);
  }
}
