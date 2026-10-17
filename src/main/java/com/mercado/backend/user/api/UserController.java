package com.mercado.backend.user.api;

import com.mercado.backend.common.api.ApiProblemDetail;
import com.mercado.backend.user.api.UserDtos.UpdateRequest;
import com.mercado.backend.user.api.UserDtos.UserResponse;
import com.mercado.backend.user.application.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
@Tag(name = "User", description = "User management endpoints")
public class UserController {
  private final UserService userService;
  private final UserApiMapper mapper;

  @GetMapping("/me")
  @Operation(
      summary = "Get current user profile",
      description = "Returns the profile data of the currently authenticated user.",
      security = @SecurityRequirement(name = "bearerAuth"))
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Successfully retrieved the current user's profile.",
        content =
            @Content(
                schema = @Schema(implementation = UserResponse.class),
                examples =
                    @ExampleObject(
                        value =
                            "{\\\"id\\\":\\\"<uuid>\\\",\\\"firstName\\\":\\\"<first-name>\\\",\\\"lastName\\\":\\\"<last-name>\\\",\\\"email\\\":\\\"<email>\\\"}"))),
    @ApiResponse(
        responseCode = "401",
        description = "Unauthenticated request",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class)))
  })
  public ResponseEntity<UserResponse> getCurrentUser(Authentication authentication) {
    Jwt jwt = (Jwt) authentication.getPrincipal();
    String email = jwt.getClaim("email");
    return issueResponse(userService.getCurrentUser(email), HttpStatus.OK);
  }

  @PutMapping("/me")
  @Operation(
      summary = "Update current user profile",
      description =
          "Updates the profile of the authenticated user. Both fields are optional: omitted fields keep their saved value, and defaultBudgetAmount: null clears the default budget.",
      security = @SecurityRequirement(name = "bearerAuth"))
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Successfully updated the current user's profile.",
        content =
            @Content(
                schema = @Schema(implementation = UserResponse.class),
                examples =
                    @ExampleObject(
                        value =
                            "{\\\"id\\\":\\\"<uuid>\\\",\\\"firstName\\\":\\\"<first-name>\\\",\\\"lastName\\\":\\\"<last-name>\\\",\\\"email\\\":\\\"<email>\\\"}"))),
    @ApiResponse(
        responseCode = "400",
        description = "Request validation failed.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class))),
    @ApiResponse(
        responseCode = "401",
        description = "Unauthenticated request",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class))),
    @ApiResponse(
        responseCode = "404",
        description = "User not found",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class)))
  })
  public ResponseEntity<UserResponse> updateCurrentUser(
      Authentication authentication, @Valid @RequestBody UpdateRequest request) {
    Jwt jwt = (Jwt) authentication.getPrincipal();
    String email = jwt.getClaim("email");
    return issueResponse(
        userService.updateCurrentUser(email, mapper.toCommand(request)), HttpStatus.OK);
  }

  private ResponseEntity<UserResponse> issueResponse(UserResponse response, HttpStatus status) {
    return ResponseEntity.status(status)
        .header(HttpHeaders.CACHE_CONTROL, "no-store")
        .header(HttpHeaders.PRAGMA, "no-cache")
        .body(response);
  }
}
