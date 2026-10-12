package com.mercado.backend.auth.api;

import com.mercado.backend.auth.application.IssuedAuthentication;
import com.mercado.backend.auth.application.LoginCommand;
import com.mercado.backend.auth.application.RegisterUserCommand;
import org.springframework.stereotype.Component;

@Component
public class AuthApiMapper {
  public RegisterUserCommand toCommand(AuthDtos.RegisterRequest request) {
    return new RegisterUserCommand(
        request.firstName(), request.lastName(), request.email(), request.password());
  }

  public LoginCommand toCommand(AuthDtos.LoginRequest request) {
    return new LoginCommand(request.email(), request.password());
  }

  public AuthDtos.TokenResponse toResponse(IssuedAuthentication authentication) {
    return new AuthDtos.TokenResponse(authentication.accessToken(), authentication.refreshToken());
  }
}
