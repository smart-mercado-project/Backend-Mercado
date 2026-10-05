package com.example.backend.auth.api;

import com.example.backend.auth.application.IssuedAuthentication;
import com.example.backend.auth.application.LoginCommand;
import com.example.backend.auth.application.RegisterAccountCommand;
import org.springframework.stereotype.Component;

@Component
public class AuthApiMapper {
  public RegisterAccountCommand toCommand(AuthDtos.RegisterRequest request) {
    return new RegisterAccountCommand(request.email(), request.password());
  }

  public LoginCommand toCommand(AuthDtos.LoginRequest request) {
    return new LoginCommand(request.email(), request.password());
  }

  public AuthDtos.TokenResponse toResponse(IssuedAuthentication authentication) {
    return new AuthDtos.TokenResponse(authentication.accessToken(), authentication.refreshToken());
  }
}
