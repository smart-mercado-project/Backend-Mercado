package com.mercado.backend.auth.api;

import com.mercado.backend.auth.api.AuthDtos.LoginRequest;
import com.mercado.backend.auth.api.AuthDtos.LogoutRequest;
import com.mercado.backend.auth.api.AuthDtos.RefreshRequest;
import com.mercado.backend.auth.api.AuthDtos.RegisterRequest;
import com.mercado.backend.auth.api.AuthDtos.ResendVerificationRequest;
import com.mercado.backend.auth.api.AuthDtos.TokenResponse;
import com.mercado.backend.auth.api.AuthDtos.VerifyRegistrationRequest;
import com.mercado.backend.auth.application.AuthService;
import com.mercado.backend.auth.application.IssuedAuthentication;
import com.mercado.backend.common.api.ApiProblemDetail;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/authentication")
@RequiredArgsConstructor
@Tag(
    name = "Authentication",
    description =
        "Register and sign in users, rotate refresh tokens, and revoke one or all device sessions. "
            + "Only `logout-all` requires a Bearer access token.")
public class AuthController {
  private final AuthService authService;
  private final AuthApiMapper mapper;

  @PostMapping("/register")
  @Operation(
      summary = "Register",
      description =
          "Starts the registration. Sends a 6-digit verification code to the given email. "
              + "The user is only created after the code is confirmed in `/register/verify`.")
  @ApiResponses({
    @ApiResponse(responseCode = "202", description = "Verification code sent."),
    @ApiResponse(
        responseCode = "400",
        description = "Request validation failed or the password exceeds the supported byte limit.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class))),
    @ApiResponse(
        responseCode = "409",
        description = "A user already exists for this email address.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class))),
    @ApiResponse(
        responseCode = "429",
        description = "A code was requested too recently.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class))),
    @ApiResponse(
        responseCode = "503",
        description = "The verification email could not be sent.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class)))
  })
  public ResponseEntity<Void> register(@Valid @RequestBody RegisterRequest request) {
    authService.startRegistration(mapper.toCommand(request));
    return ResponseEntity.accepted().build();
  }

  @PostMapping("/register/verify")
  @Operation(
      summary = "Verify registration",
      description =
          "Completes the registration by validating the 6-digit code sent to the user's email. "
              + "On success the user is created and the device session is started: the JSON "
              + "response contains `accessToken` and `refreshToken`. A wrong code consumes one "
              + "attempt; after too many attempts or when the code expires, the registration "
              + "must be started again.")
  @ApiResponses({
    @ApiResponse(
        responseCode = "201",
        description = "Email confirmed, user created and device credentials issued.",
        content =
            @Content(
                schema = @Schema(implementation = TokenResponse.class),
                examples =
                    @ExampleObject(
                        value =
                            "{\"accessToken\":\"<jwt>\",\"refreshToken\":\"<opaque-refresh-token>\"}"))),
    @ApiResponse(
        responseCode = "400",
        description =
            "Request validation failed, or the code is invalid, expired or the attempt limit was reached.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class))),
    @ApiResponse(
        responseCode = "409",
        description = "A user already exists for this email address.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class)))
  })
  public ResponseEntity<TokenResponse> verifyRegistration(
      @Valid @RequestBody VerifyRegistrationRequest request) {
    return issueResponse(
        authService.verifyRegistration(mapper.toCommand(request)), HttpStatus.CREATED);
  }

  @PostMapping("/register/resend")
  @Operation(
      summary = "Resend verification code",
      description =
          "Sends a new 6-digit code to the email of a pending registration. The previous code "
              + "is invalidated and the attempt counter is reset. Returns 202 whether or not a "
              + "registration is pending for the email, to prevent user enumeration.")
  @ApiResponses({
    @ApiResponse(responseCode = "202", description = "Request accepted."),
    @ApiResponse(
        responseCode = "400",
        description = "Request validation failed.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class))),
    @ApiResponse(
        responseCode = "429",
        description = "A code was requested too recently. Wait before trying again.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class))),
    @ApiResponse(
        responseCode = "503",
        description = "The verification email could not be sent.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class)))
  })
  public ResponseEntity<Void> resendVerificationCode(
      @Valid @RequestBody ResendVerificationRequest request) {
    authService.resendVerificationCode(mapper.toCommand(request));
    return ResponseEntity.accepted().build();
  }

  @PostMapping("/login")
  @Operation(
      summary = "Login",
      description =
          "Authenticates the user and starts an independent session for this device. The "
              + "JSON response contains `accessToken` and `refreshToken`; the user identifier "
              + "is already available in the access JWT `sub` claim. Access tokens last 15 "
              + "minutes by default. Refresh rotation keeps the session active without an "
              + "inactivity timeout, up to its 90-day absolute lifetime.")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Credentials accepted and device tokens issued.",
        content =
            @Content(
                schema = @Schema(implementation = TokenResponse.class),
                examples =
                    @ExampleObject(
                        value =
                            "{\"accessToken\":\"<jwt>\",\"refreshToken\":\"<opaque-refresh-token>\"}"))),
    @ApiResponse(
        responseCode = "400",
        description = "Request validation failed.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class))),
    @ApiResponse(
        responseCode = "401",
        description = "Email or password is incorrect.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class)))
  })
  public ResponseEntity<TokenResponse> login(@Valid @RequestBody LoginRequest request) {
    return issueResponse(authService.login(mapper.toCommand(request)), HttpStatus.OK);
  }

  @PostMapping("/refresh")
  @Operation(
      summary = "Refresh",
      description =
          "Call shortly before the access token expires and send the current `refreshToken` in "
              + "the JSON body. The server consumes it and returns a new `accessToken` and a "
              + "rotated `refreshToken`. Replace both stored values together and allow only one "
              + "refresh request at a time. An expired, revoked, or reused refresh token returns "
              + "401 with `code: INVALID_REFRESH_TOKEN`; clear the stored tokens and sign in "
              + "again.")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Refresh token consumed; a new access and refresh token pair is returned.",
        content =
            @Content(
                schema = @Schema(implementation = TokenResponse.class),
                examples =
                    @ExampleObject(
                        value =
                            "{\"accessToken\":\"<jwt>\",\"refreshToken\":\"<rotated-opaque-refresh-token>\"}"))),
    @ApiResponse(
        responseCode = "400",
        description = "Request validation failed.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class))),
    @ApiResponse(
        responseCode = "401",
        description = "Refresh token is invalid, expired, revoked, or was already consumed.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class)))
  })
  public ResponseEntity<TokenResponse> refresh(@Valid @RequestBody RefreshRequest request) {
    return issueResponse(authService.refresh(request.refreshToken()), HttpStatus.OK);
  }

  @PostMapping("/logout")
  @Operation(
      summary = "Logout",
      description =
          "Revokes the device session identified by the `refreshToken` in the JSON body. An "
              + "already-issued access token can remain valid for up to 15 minutes.")
  @ApiResponses({
    @ApiResponse(responseCode = "204", description = "Logout accepted; no response body."),
    @ApiResponse(
        responseCode = "400",
        description = "Request validation failed.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class)))
  })
  public ResponseEntity<Void> logout(@Valid @RequestBody LogoutRequest request) {
    authService.logout(request.refreshToken());
    return ResponseEntity.noContent().build();
  }

  @PostMapping("/logout-all")
  @Operation(
      summary = "Logout all",
      description =
          "Revokes every refresh-token session for the authenticated user. Existing access "
              + "tokens can remain valid until their 15-minute expiration.")
  @SecurityRequirement(name = "bearerAuth")
  @ApiResponses({
    @ApiResponse(responseCode = "204", description = "All refresh sessions were revoked."),
    @ApiResponse(
        responseCode = "401",
        description =
            "Access token is missing, invalid, or expired. The response includes a "
                + "WWW-Authenticate bearer challenge.",
        headers =
            @Header(name = "WWW-Authenticate", description = "Bearer authentication challenge."))
  })
  public ResponseEntity<Void> logoutAll(@AuthenticationPrincipal Jwt jwt) {
    authService.logoutAll(UUID.fromString(jwt.getSubject()));
    return ResponseEntity.noContent().build();
  }

  @PostMapping("/forgot-password")
  @Operation(
      summary = "Forgot password",
      description =
          "Generates a time-limited password reset token and sends an email to the user if the "
              + "account exists. Always returns 200 OK to prevent user enumeration.")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Reset request accepted. An email is sent if the account exists."),
    @ApiResponse(
        responseCode = "400",
        description = "Request validation failed.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class)))
  })
  public ResponseEntity<Void> forgotPassword(
      @Valid @RequestBody AuthDtos.ForgotPasswordRequest request) {
    authService.forgotPassword(mapper.toCommand(request));
    return ResponseEntity.ok().build();
  }

  @PostMapping("/reset-password")
  @Operation(
      summary = "Reset password",
      description =
          "Validates a time-limited reset token, updates the user's password, and revokes active sessions.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Password reset successfully."),
    @ApiResponse(
        responseCode = "400",
        description =
            "The token is invalid, expired, already consumed, or the password is invalid.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class)))
  })
  public ResponseEntity<Void> resetPassword(
      @Valid @RequestBody AuthDtos.ResetPasswordRequest request) {
    authService.resetPassword(mapper.toCommand(request));
    return ResponseEntity.ok().build();
  }

  private ResponseEntity<TokenResponse> issueResponse(
      IssuedAuthentication authentication, HttpStatus status) {
    return ResponseEntity.status(status)
        .header(HttpHeaders.CACHE_CONTROL, "no-store")
        .header(HttpHeaders.PRAGMA, "no-cache")
        .body(mapper.toResponse(authentication));
  }
}
