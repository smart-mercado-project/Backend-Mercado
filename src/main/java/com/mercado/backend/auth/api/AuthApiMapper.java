package com.mercado.backend.auth.api;

import com.mercado.backend.auth.application.ForgotPasswordCommand;
import com.mercado.backend.auth.application.IssuedAuthentication;
import com.mercado.backend.auth.application.LoginCommand;
import com.mercado.backend.auth.application.RegisterUserCommand;
import com.mercado.backend.auth.application.ResendVerificationCommand;
import com.mercado.backend.auth.application.ResetPasswordCommand;
import com.mercado.backend.auth.application.VerifyRegistrationCommand;
import com.mercado.backend.auth.application.VerifyResetCodeCommand;
import org.springframework.stereotype.Component;

@Component
public class AuthApiMapper {
  public RegisterUserCommand toCommand(AuthDtos.RegisterRequest request) {
    return new RegisterUserCommand(
        request.fullName(),
        request.email(),
        request.password(),
        request.defaultBudgetAmount(),
        request.acceptedTermsVersion());
  }

  public VerifyRegistrationCommand toCommand(AuthDtos.VerifyRegistrationRequest request) {
    return new VerifyRegistrationCommand(request.email(), request.code());
  }

  public ResendVerificationCommand toCommand(AuthDtos.ResendVerificationRequest request) {
    return new ResendVerificationCommand(request.email());
  }

  public LoginCommand toCommand(AuthDtos.LoginRequest request) {
    return new LoginCommand(request.email(), request.password());
  }

  public ForgotPasswordCommand toCommand(AuthDtos.ForgotPasswordRequest request) {
    return new ForgotPasswordCommand(request.email());
  }

  public VerifyResetCodeCommand toCommand(AuthDtos.VerifyResetCodeRequest request) {
    return new VerifyResetCodeCommand(request.email(), request.code());
  }

  public ResetPasswordCommand toCommand(AuthDtos.ResetPasswordRequest request) {
    return new ResetPasswordCommand(request.email(), request.code(), request.newPassword());
  }

  public AuthDtos.TokenResponse toResponse(IssuedAuthentication authentication) {
    return new AuthDtos.TokenResponse(authentication.accessToken(), authentication.refreshToken());
  }
}
