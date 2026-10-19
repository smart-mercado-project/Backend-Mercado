package com.example.backend.auth.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class AuthDtos {
  private AuthDtos() {}

  public record RegisterRequest(
      @NotBlank
          @Email
          @Pattern(
              regexp = "^[A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]+@[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)+$",
              message = "Email must contain a complete domain")
          @Size(max = 254)
          String email,
      @NotBlank @Size(min = 12, max = 72) String password) {}

  public record LoginRequest(@NotBlank @Email String email, @NotBlank String password) {}

  public record RefreshRequest(
      @Schema(description = "Current opaque refresh token. A successful request consumes it.")
          @NotBlank
          String refreshToken) {}

  public record LogoutRequest(
      @Schema(description = "Refresh token identifying the device session to revoke.") @NotBlank
          String refreshToken) {}

  public record TokenResponse(
      @Schema(description = "Short-lived signed JWT for bearer authentication.") String accessToken,
      @Schema(description = "Opaque token used to renew or revoke this device session.")
          String refreshToken) {}
}
