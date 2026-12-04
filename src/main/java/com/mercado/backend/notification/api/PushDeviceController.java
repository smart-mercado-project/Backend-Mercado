package com.mercado.backend.notification.api;

import com.mercado.backend.common.api.ApiProblemDetail;
import com.mercado.backend.notification.application.PushDeviceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Notifications")
public class PushDeviceController {
  private final PushDeviceService devices;

  @PostMapping("/api/me/push-devices")
  @Operation(
      summary = "Register or refresh a push device",
      description =
          "Registers the FCM token of the user's device, or refreshes it when it is already "
              + "known. A token that belonged to another account moves to the current user.")
  @ApiResponses({
    @ApiResponse(responseCode = "204", description = "Device registered or refreshed."),
    @ApiResponse(
        responseCode = "400",
        description = "Request validation failed.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class))),
    @ApiResponse(
        responseCode = "401",
        description = "Unauthenticated request.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class)))
  })
  public ResponseEntity<Void> register(
      @AuthenticationPrincipal Jwt jwt,
      @Valid @RequestBody PushDtos.RegisterDeviceRequest request) {
    devices.register(UUID.fromString(jwt.getSubject()), request.token(), request.platform());
    return ResponseEntity.noContent().build();
  }

  @DeleteMapping("/api/me/push-devices/{token}")
  @Operation(
      summary = "Remove a push device",
      description = "Stops notifications to this device token. Only the owner can remove it.")
  @ApiResponses({
    @ApiResponse(responseCode = "204", description = "Device removed."),
    @ApiResponse(
        responseCode = "401",
        description = "Unauthenticated request.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class))),
    @ApiResponse(
        responseCode = "404",
        description = "The token is unknown or belongs to another user.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class)))
  })
  public ResponseEntity<Void> remove(@AuthenticationPrincipal Jwt jwt, @PathVariable String token) {
    devices.remove(UUID.fromString(jwt.getSubject()), token);
    return ResponseEntity.noContent().build();
  }
}
