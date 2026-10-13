package com.mercado.backend.history.api;

import com.mercado.backend.common.api.ApiProblemDetail;
import com.mercado.backend.history.application.PurchaseCompletionService;
import com.mercado.backend.history.application.PurchaseQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.net.URI;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Purchases", description = "Completing a shopping session and the purchase history.")
public class PurchaseController {
  private final PurchaseCompletionService completion;
  private final PurchaseQueryService purchases;
  private final HistoryApiMapper mapper;

  @PostMapping("/api/shopping-sessions/{sessionId}/complete")
  @Operation(
      summary = "Complete a shopping session",
      description =
          "Records the active cart lines as an immutable purchase and closes the session. "
              + "Idempotent: repeating the request returns the same purchase with 200.")
  @ApiResponses({
    @ApiResponse(responseCode = "201", description = "Purchase recorded."),
    @ApiResponse(responseCode = "200", description = "The session was already completed."),
    @ApiResponse(
        responseCode = "409",
        description =
            "`EMPTY_CART`, `SHOPPING_SESSION_NOT_ACTIVE`, or `CATALOG_ITEM_UNAVAILABLE` for an active line linked to a deactivated SKU.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class)))
  })
  public ResponseEntity<HistoryDtos.PurchaseResponse> complete(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID sessionId) {
    PurchaseCompletionService.Completion result = completion.complete(userId(jwt), sessionId);
    HistoryDtos.PurchaseResponse body = mapper.toResponse(result.purchase());
    return result.created()
        ? ResponseEntity.created(URI.create("/api/purchases/" + body.id())).body(body)
        : ResponseEntity.ok(body);
  }

  @GetMapping("/api/purchases")
  @Operation(summary = "List purchases", description = "Most recent first; lines are omitted.")
  public HistoryDtos.PurchasePageResponse list(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    PurchaseQueryService.PurchasePage result = purchases.list(userId(jwt), page, size);
    return new HistoryDtos.PurchasePageResponse(
        result.items().stream().map(mapper::toResponse).toList(),
        result.page(),
        result.size(),
        result.total());
  }

  @GetMapping("/api/purchases/{purchaseId}")
  @Operation(
      summary = "Get a purchase",
      description =
          "Returns purchase lines and the final manual checklist snapshot from the completed session, including planned entries that were not purchased.")
  public HistoryDtos.PurchaseResponse get(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID purchaseId) {
    return mapper.toResponse(purchases.get(userId(jwt), purchaseId));
  }

  static UUID userId(Jwt jwt) {
    return UUID.fromString(jwt.getSubject());
  }
}
