package com.mercado.backend.shopping.api;

import com.mercado.backend.common.api.ApiProblemDetail;
import com.mercado.backend.common.application.InvalidOperationException;
import com.mercado.backend.shopping.application.ChecklistService;
import com.mercado.backend.shopping.application.ShoppingSessionService;
import com.mercado.backend.shopping.application.ShoppingSessionView;
import com.mercado.backend.shopping.application.ShoppingSessionWrite;
import com.mercado.backend.shopping.model.ChecklistStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/shopping-sessions")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(
    name = "Shopping sessions",
    description =
        "The shopping trip in progress: an optional budget, a copied list checklist and the cart. "
            + "A user has at most one ACTIVE session. Every response carries the server-calculated `summary`.")
public class ShoppingSessionController {
  private final ShoppingSessionService sessions;
  private final ShoppingApiMapper mapper;
  private final ChecklistService checklist;

  @PostMapping
  @Operation(
      summary = "Start a shopping session",
      description =
          "Starts a trip with an optional purchase budget and copies the selected list into a session checklist snapshot. Empty lists are allowed; checklist statuses are managed manually and the final state is retained in purchase history.")
  @ApiResponses({
    @ApiResponse(responseCode = "201", description = "Session started."),
    @ApiResponse(
        responseCode = "200",
        description =
            "The `id` already identifies a session of this user. That session is returned "
                + "whatever its status, and nothing changes."),
    @ApiResponse(
        responseCode = "400",
        description = "`VALIDATION_FAILED`.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class))),
    @ApiResponse(
        responseCode = "409",
        description =
            "`ACTIVE_SHOPPING_SESSION_EXISTS`, or `CLIENT_ID_CONFLICT` (the `id` identifies "
                + "another user's session).",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class)))
  })
  public ResponseEntity<ShoppingDtos.SessionResponse> start(
      @AuthenticationPrincipal Jwt jwt,
      @Valid @RequestBody ShoppingDtos.StartSessionRequest request) {
    ShoppingSessionWrite result = sessions.start(userId(jwt), mapper.toCommand(request));
    ShoppingSessionView view = result.session();
    return result.created()
        ? ResponseEntity.created(URI.create("/api/shopping-sessions/" + view.id()))
            .body(mapper.toResponse(view))
        : ResponseEntity.ok(mapper.toResponse(view));
  }

  @GetMapping("/active")
  @Operation(
      summary = "Get the active shopping session",
      description = "Returns 404 `NO_ACTIVE_SHOPPING_SESSION` when the user is not shopping.")
  public ShoppingDtos.SessionResponse active(@AuthenticationPrincipal Jwt jwt) {
    return mapper.toResponse(sessions.getActive(userId(jwt)));
  }

  @GetMapping("/{sessionId}")
  @Operation(
      summary = "Get a shopping session",
      description = "Returns the session budget, checklist, cart and calculated totals.")
  public ShoppingDtos.SessionResponse get(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID sessionId) {
    return mapper.toResponse(sessions.get(userId(jwt), sessionId));
  }

  @PatchMapping("/{sessionId}")
  @Operation(
      summary = "Change the budget",
      description = "`budgetAmount` replaces the budget; `null` removes it.")
  @ApiResponse(
      responseCode = "409",
      description = "`SHOPPING_SESSION_NOT_ACTIVE`.",
      content = @Content(schema = @Schema(implementation = ApiProblemDetail.class)))
  public ShoppingDtos.SessionResponse update(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID sessionId,
      @Valid @RequestBody ShoppingDtos.UpdateSessionRequest request) {
    return mapper.toResponse(
        sessions.changeBudget(userId(jwt), sessionId, mapper.toCommand(request)));
  }

  @PostMapping("/{sessionId}/cancel")
  @Operation(
      summary = "Cancel a shopping session",
      description = "Ends the trip without recording a purchase.")
  public ShoppingDtos.SessionResponse cancel(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID sessionId) {
    return mapper.toResponse(sessions.cancel(userId(jwt), sessionId));
  }

  @PatchMapping("/{sessionId}/checklist-items/{itemId}")
  @Operation(
      summary = "Update checklist status",
      description =
          "Checklist status is manual. Marking an item `CHECKED` does not record a purchase; add a cart line separately. Use `PENDING`, `CHECKED` or `SKIPPED`; an item can be skipped only when it has no active linked cart lines. The final statuses are included in purchase history.")
  public ShoppingDtos.SessionResponse checklistStatus(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID sessionId,
      @PathVariable UUID itemId,
      @Valid @RequestBody ShoppingDtos.ChecklistStatusRequest request) {
    ChecklistStatus status;
    try {
      status = ChecklistStatus.valueOf(request.status());
    } catch (IllegalArgumentException invalid) {
      throw new InvalidOperationException(
          "INVALID_CHECKLIST_STATUS",
          "Invalid checklist status",
          "Use PENDING, CHECKED or SKIPPED.");
    }
    return mapper.toResponse(checklist.changeStatus(userId(jwt), sessionId, itemId, status));
  }

  static UUID userId(Jwt jwt) {
    return UUID.fromString(jwt.getSubject());
  }
}
