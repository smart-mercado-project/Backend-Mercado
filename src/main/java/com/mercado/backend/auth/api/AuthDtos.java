package com.mercado.backend.auth.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public final class AuthDtos {
  private AuthDtos() {}

  @Schema(name = "RegisterRequest", description = "Information for registering a new user.")
  public record RegisterRequest(
      @Schema(description = "User's full name.", example = "Developer User")
          @NotBlank
          @Size(min = 1, max = 200)
          String fullName,
      @Schema(description = "User email address.", example = "developer@example.test")
          @NotBlank
          @Email
          @Size(max = 254)
          String email,
      @Schema(description = "Password with at least 12 characters and no more than 72 UTF-8 bytes.")
          @NotBlank
          @Size(min = 12, max = 72)
          String password,
      @Schema(
              description = "Optional default budget for new shopping sessions.",
              example = "200.50")
          @DecimalMin("0.00")
          @Digits(integer = 12, fraction = 2)
          BigDecimal defaultBudgetAmount,
      @Schema(
              description =
                  "Version of the terms of use and privacy policy the user accepted, as shown by"
                      + " the app. Stored as received.",
              example = "2026-11-07")
          @NotBlank
          @Size(max = 32)
          String acceptedTermsVersion) {}

  @Schema(name = "VerifyRegistrationRequest", description = "Verifies a new user registration.")
  public record VerifyRegistrationRequest(
      @Schema(description = "Email used in the registration.", example = "developer@example.test")
          @NotBlank
          @Email
          String email,
      @Schema(description = "6-digit code sent by email.", example = "483920")
          @NotBlank
          @Pattern(regexp = "\\d{6}")
          String code) {}

  @Schema(name = "ResendVerificationRequest", description = "Resends the verification code.")
  public record ResendVerificationRequest(
      @Schema(description = "Email used in the registration.", example = "developer@example.test")
          @NotBlank
          @Email
          String email) {}

  @Schema(name = "LoginRequest", description = "Credentials for an existing user.")
  public record LoginRequest(
      @Schema(description = "User email address.", example = "developer@example.test")
          @NotBlank
          @Email
          String email,
      @Schema(description = "The user's password.") @NotBlank String password) {}

  @Schema(name = "RefreshRequest", description = "Consumes the current refresh token.")
  public record RefreshRequest(
      @Schema(description = "Current opaque refresh token. A successful request consumes it.")
          @NotBlank
          String refreshToken) {}

  @Schema(name = "LogoutRequest", description = "Identifies the device session to revoke.")
  public record LogoutRequest(
      @Schema(description = "Refresh token identifying the device session to revoke.") @NotBlank
          String refreshToken) {}

  @Schema(name = "TokenResponse", description = "Credentials issued for a device session.")
  public record TokenResponse(
      @Schema(
              description =
                  "Short-lived signed JWT. Send it as a Bearer token to protected operations.")
          String accessToken,
      @Schema(description = "Opaque token used to renew or revoke this device session.")
          String refreshToken) {}

  @Schema(
      name = "ForgotPasswordRequest",
      description = "Email address for requesting password reset.")
  public record ForgotPasswordRequest(
      @Schema(description = "User email address.", example = "developer@example.test")
          @NotBlank
          @Email
          @Size(max = 254)
          String email) {}

  @Schema(
      name = "VerifyResetCodeRequest",
      description = "Checks a password-reset code before the new password is chosen.")
  public record VerifyResetCodeRequest(
      @Schema(description = "User email address.", example = "developer@example.test")
          @NotBlank
          @Email
          @Size(max = 254)
          String email,
      @Schema(description = "6-digit code sent by email.", example = "483920")
          @NotBlank
          @Pattern(regexp = "\\d{6}")
          String code) {}

  @Schema(name = "ResetPasswordRequest", description = "Password-reset code and the new password.")
  public record ResetPasswordRequest(
      @Schema(description = "User email address.", example = "developer@example.test")
          @NotBlank
          @Email
          @Size(max = 254)
          String email,
      @Schema(description = "6-digit code sent by email.", example = "483920")
          @NotBlank
          @Pattern(regexp = "\\d{6}")
          String code,
      @Schema(
              description =
                  "New password with at least 12 characters and no more than 72 UTF-8 bytes.")
          @NotBlank
          @Size(min = 12, max = 72)
          String newPassword) {}
}
