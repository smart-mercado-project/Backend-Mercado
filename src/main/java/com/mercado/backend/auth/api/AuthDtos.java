package com.mercado.backend.auth.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class AuthDtos {
  private AuthDtos() {}

  @Schema(name = "RegisterRequest", description = "Credentials for creating a user.")
  public record RegisterRequest(
      @Schema(description = "User's first name.", example = "Ana")
          @NotBlank
          @Size(min = 1, max = 50)
          String firstName,
      @Schema(description = "User's last name.", example = "García")
          @NotBlank
          @Size(min = 1, max = 50)
          String lastName,
      @Schema(description = "User email address.", example = "ana@example.com")
          @NotBlank
          @Email
          @Size(max = 254)
          String email,
      @Schema(description = "Password with at least 12 characters and no more than 72 UTF-8 bytes.")
          @NotBlank
          @Size(min = 12, max = 72)
          String password) {}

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

  @Schema(name = "ResetPasswordRequest", description = "Password reset token and new password.")
  public record ResetPasswordRequest(
      @Schema(description = "Opaque password reset token received via email.") @NotBlank
          String token,
      @Schema(
              description =
                  "New password with at least 12 characters and no more than 72 UTF-8 bytes.")
          @NotBlank
          @Size(min = 12, max = 72)
          String newPassword) {}
}
