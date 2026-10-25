package com.mercado.backend.user.application;

import com.mercado.backend.common.application.ResourceNotFoundException;

public class UserNotFoundException extends ResourceNotFoundException {
  public UserNotFoundException() {
    super("USER_NOT_FOUND", "User not found", "The authenticated user no longer exists.");
  }
}
