package com.mercado.backend.user.api;

import com.mercado.backend.common.api.ApiProblemDetail;
import com.mercado.backend.user.api.UserDtos.UpdateRequest;
import com.mercado.backend.user.api.UserDtos.UserResponse;
import com.mercado.backend.user.application.UserProfileView;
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
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "User", description = "The authenticated user's profile: name and default budget.")
public class UserController {
  private static final String PROFILE_EXAMPLE =
      "{\"fullName\":\"Developer User\",\"email\":\"developer@example.test\","
          + "\"defaultBudgetAmount\":\"200.50\",\"updatedAt\":\"2026-10-25T12:00:00Z\"}";

  private final UserService userService;
  private final UserApiMapper mapper;

  @GetMapping("/me")
  @Operation(
      summary = "Get current user profile",
      description = "Returns the profile data of the currently authenticated user.")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Successfully retrieved the current user's profile.",
        content =
            @Content(
                schema = @Schema(implementation = UserResponse.class),
                examples = @ExampleObject(value = PROFILE_EXAMPLE))),
    @ApiResponse(
        responseCode = "401",
        description = "Unauthenticated request.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class))),
    @ApiResponse(
        responseCode = "404",
        description = "`USER_NOT_FOUND`: the authenticated user no longer exists.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class)))
  })
  public ResponseEntity<UserResponse> getCurrentUser(@AuthenticationPrincipal Jwt jwt) {
    return respond(userService.getCurrentUser(userId(jwt)));
  }

  @PatchMapping("/me")
  @Operation(
      summary = "Update current user profile",
      description =
          "Updates the profile of the authenticated user. Both fields are optional: omitted "
              + "fields keep their saved value, and `defaultBudgetAmount: null` clears the "
              + "default budget.")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Successfully updated the current user's profile.",
        content =
            @Content(
                schema = @Schema(implementation = UserResponse.class),
                examples = @ExampleObject(value = PROFILE_EXAMPLE))),
    @ApiResponse(
        responseCode = "400",
        description = "Request validation failed.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class))),
    @ApiResponse(
        responseCode = "401",
        description = "Unauthenticated request.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class))),
    @ApiResponse(
        responseCode = "404",
        description = "`USER_NOT_FOUND`: the authenticated user no longer exists.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class)))
  })
  public ResponseEntity<UserResponse> updateCurrentUser(
      @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody UpdateRequest request) {
    return respond(userService.updateCurrentUser(userId(jwt), mapper.toCommand(request)));
  }

  private ResponseEntity<UserResponse> respond(UserProfileView view) {
    return ResponseEntity.ok()
        .header(HttpHeaders.CACHE_CONTROL, "no-store")
        .header(HttpHeaders.PRAGMA, "no-cache")
        .body(mapper.toResponse(view));
  }

  private static UUID userId(Jwt jwt) {
    return UUID.fromString(jwt.getSubject());
  }
}
