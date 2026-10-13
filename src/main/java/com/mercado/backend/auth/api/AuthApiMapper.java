package com.mercado.backend.auth.api;

import com.mercado.backend.auth.application.ForgotPasswordCommand;
import com.mercado.backend.auth.application.IssuedAuthentication;
import com.mercado.backend.auth.application.LoginCommand;
import com.mercado.backend.auth.application.RegisterUserCommand;
import com.mercado.backend.auth.application.ResetPasswordCommand;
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

  public ForgotPasswordCommand toCommand(AuthDtos.ForgotPasswordRequest request) {
    return new ForgotPasswordCommand(request.email());
  }

  public ResetPasswordCommand toCommand(AuthDtos.ResetPasswordRequest request) {
    return new ResetPasswordCommand(request.token(), request.newPassword());
  }

  public AuthDtos.TokenResponse toResponse(IssuedAuthentication authentication) {
    return new AuthDtos.TokenResponse(authentication.accessToken(), authentication.refreshToken());
  }
}
