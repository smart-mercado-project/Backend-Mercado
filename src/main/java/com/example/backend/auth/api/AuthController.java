package com.example.backend.auth.api;

import com.example.backend.auth.api.AuthDtos.LoginRequest;
import com.example.backend.auth.api.AuthDtos.LogoutRequest;
import com.example.backend.auth.api.AuthDtos.RefreshRequest;
import com.example.backend.auth.api.AuthDtos.RegisterRequest;
import com.example.backend.auth.api.AuthDtos.TokenResponse;
import com.example.backend.auth.application.AuthService;
import com.example.backend.auth.application.IssuedAuthentication;
import io.swagger.v3.oas.annotations.Operation;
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
        "Login and registration return an access JWT and an opaque refresh token in JSON. "
            + "Refresh tokens rotate on every renewal; the server stores only their hashes. "
            + "Each device session has a 90-day absolute lifetime and no inactivity timeout.")
public class AuthController {
  private final AuthService authService;
  private final AuthApiMapper mapper;

  @PostMapping("/register")
  @Operation(
      summary = "Register",
      description =
          "Creates an account and starts a device session. The JSON response contains "
              + "`accessToken` and `refreshToken`. Store the refresh token using the secure "
              + "storage provided by the client platform; send it only to the refresh and logout "
              + "endpoints over HTTPS.")
  public ResponseEntity<TokenResponse> register(@Valid @RequestBody RegisterRequest request) {
    return issueResponse(authService.register(mapper.toCommand(request)), HttpStatus.CREATED);
  }

  @PostMapping("/login")
  @Operation(
      summary = "Login",
      description =
          "Authenticates the account and starts an independent session for this device. The "
              + "JSON response contains `accessToken` and `refreshToken`; the account identifier "
              + "is already available in the access JWT `sub` claim. Access tokens last 15 "
              + "minutes by default. Refresh rotation keeps the session active without an "
              + "inactivity timeout, up to its 90-day absolute lifetime.")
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
  public ResponseEntity<TokenResponse> refresh(@Valid @RequestBody RefreshRequest request) {
    return issueResponse(authService.refresh(request.refreshToken()), HttpStatus.OK);
  }

  @PostMapping("/logout")
  @Operation(
      summary = "Logout",
      description =
          "Revokes the device session identified by the `refreshToken` in the JSON body. An "
              + "already-issued access token can remain valid for up to 15 minutes.")
  public ResponseEntity<Void> logout(@Valid @RequestBody LogoutRequest request) {
    authService.logout(request.refreshToken());
    return ResponseEntity.noContent().build();
  }

  @PostMapping("/logout-all")
  @Operation(
      summary = "Logout all",
      description =
          "Revokes every refresh-token session for the authenticated account. Existing access "
              + "tokens can remain valid until their 15-minute expiration.")
  @SecurityRequirement(name = "bearerAuth")
  public ResponseEntity<Void> logoutAll(@AuthenticationPrincipal Jwt jwt) {
    authService.logoutAll(UUID.fromString(jwt.getSubject()));
    return ResponseEntity.noContent().build();
  }

  private ResponseEntity<TokenResponse> issueResponse(
      IssuedAuthentication authentication, HttpStatus status) {
    return ResponseEntity.status(status)
        .header(HttpHeaders.CACHE_CONTROL, "no-store")
        .header(HttpHeaders.PRAGMA, "no-cache")
        .body(mapper.toResponse(authentication));
  }
}
