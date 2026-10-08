package com.mercado.backend.auth.application;

public class InvalidRefreshTokenException extends RuntimeException {
  public InvalidRefreshTokenException() {
    super("The refresh token is invalid or the session is no longer active.");
  }
}
