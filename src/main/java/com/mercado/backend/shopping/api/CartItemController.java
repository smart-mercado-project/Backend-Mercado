package com.mercado.backend.shopping.api;

import static com.mercado.backend.shopping.api.ShoppingSessionController.userId;

import com.mercado.backend.common.api.ApiProblemDetail;
import com.mercado.backend.common.application.InvalidOperationException;
import com.mercado.backend.shopping.application.CartItemService;
import com.mercado.backend.shopping.application.ShoppingSessionWrite;
import com.mercado.backend.shopping.application.SubstitutionService;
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
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/shopping-sessions/{sessionId}")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(
    name = "Cart",
    description =
        "Cart lines of an active session. Every change returns the whole session with recalculated "
            + "totals. The budget never blocks a change.")
public class CartItemController {
  private final CartItemService cartItems;
  private final SubstitutionService substitutions;
  private final ShoppingApiMapper mapper;

  @PostMapping("/cart-items")
  @Operation(
      summary = "Add a cart item",
      requestBody =
          @io.swagger.v3.oas.annotations.parameters.RequestBody(
              description =
                  "For a catalog barcode, send only the barcode and shopper-entered quantity and price. "
                      + "The catalog supplies product identity.",
              content =
                  @Content(
                      mediaType = "application/json",
                      examples =
                          @ExampleObject(
                              name = "Add by barcode",
                              summary = "Resolve identity from the catalog",
                              value =
                                  "{\"barcode\":\"7891000100103\",\"quantity\":\"4\","
                                      + "\"unit\":\"PACKAGE\",\"priceAmount\":\"13.90\","
                                      + "\"priceUnit\":\"PACKAGE\"}"))))
  @ApiResponses({
    @ApiResponse(
        responseCode = "201",
        description = "Item added; the updated session is returned."),
    @ApiResponse(
        responseCode = "200",
        description =
            "The `id` was already used by a line of this session, even if the trip has ended. "
                + "The session is returned and nothing changes; a different payload is ignored."),
    @ApiResponse(
        responseCode = "400",
        description =
            "`INVALID_GTIN` means the barcode is not an accepted GTIN (8, 12, 13, or 14 digits "
                + "with a valid check digit; restricted store-internal and variable-weight codes "
                + "are rejected). Other codes: `VALIDATION_FAILED`, `INVALID_CART_ITEM`, `UNKNOWN_UNIT`, "
                + "`INCOMPATIBLE_UNITS`.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class))),
    @ApiResponse(
        responseCode = "404",
        description =
            "`SHOPPING_SESSION_NOT_FOUND`, `CHECKLIST_ITEM_NOT_FOUND`, or `SKU_NOT_FOUND`.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class))),
    @ApiResponse(
        responseCode = "409",
        description =
            "`SHOPPING_SESSION_NOT_ACTIVE`, `CHECKLIST_ITEM_SKIPPED`, `CATALOG_IDENTITY_MISMATCH`, "
                + "or `CLIENT_ID_CONFLICT` (the `id` belongs to a line outside this session).",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class)))
  })
  public ResponseEntity<ShoppingDtos.SessionResponse> add(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID sessionId,
      @Valid @RequestBody ShoppingDtos.AddCartItemRequest request) {
    ShoppingSessionWrite result = cartItems.add(userId(jwt), sessionId, mapper.toCommand(request));
    return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK)
        .body(mapper.toResponse(result.session()));
  }

  @PatchMapping("/cart-items/{itemId}")
  @Operation(
      summary = "Edit a cart item",
      description =
          "Catalog-linked lines accept quantity and price changes; descriptive fields return 409 `CATALOG_IDENTITY_READ_ONLY`.")
  public ShoppingDtos.SessionResponse update(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID sessionId,
      @PathVariable UUID itemId,
      @Valid @RequestBody ShoppingDtos.UpdateCartItemRequest request) {
    return mapper.toResponse(
        cartItems.update(userId(jwt), sessionId, itemId, mapper.toCommand(request)));
  }

  @PatchMapping("/cart-items/{itemId}/checklist-link")
  @Operation(
      summary = "Update a cart item's checklist link",
      description =
          "Set `sessionListItemId` to an entry in this session's checklist, or send `null` to unlink it. Linking does not change the checklist's manually managed status.")
  public ShoppingDtos.SessionResponse link(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID sessionId,
      @PathVariable UUID itemId,
      @RequestBody ShoppingDtos.ChecklistLinkRequest request) {
    if (!request.isPresent()) {
      throw new InvalidOperationException(
          "INVALID_CHECKLIST_LINK",
          "Invalid checklist link",
          "Send sessionListItemId, using null to unlink.");
    }
    return mapper.toResponse(
        cartItems.link(userId(jwt), sessionId, itemId, request.getSessionListItemId()));
  }

  @DeleteMapping("/cart-items/{itemId}")
  @Operation(
      summary = "Remove a cart item",
      description = "Idempotent: removing an already removed item returns the session again.")
  public ShoppingDtos.SessionResponse remove(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID sessionId, @PathVariable UUID itemId) {
    return mapper.toResponse(cartItems.remove(userId(jwt), sessionId, itemId));
  }

  @PostMapping("/cart-items/{itemId}/substitutions")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(
      summary = "Replace a cart item",
      description =
          "Adds the replacement as an active line, marks the original as replaced, and records "
              + "the decision-time estimate. The replacement follows the same catalog identity rules as adding an item.")
  public ShoppingDtos.SessionResponse substitute(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID sessionId,
      @PathVariable UUID itemId,
      @Valid @RequestBody ShoppingDtos.SubstituteRequest request) {
    return mapper.toResponse(
        substitutions.substitute(
            userId(jwt), sessionId, itemId, mapper.toCommand(request.replacement())));
  }

  @PostMapping("/substitutions/{substitutionId}/revert")
  @Operation(
      summary = "Revert a substitution",
      description =
          "Restores the original line while the replacement is still active; otherwise 409 "
              + "`SUBSTITUTION_NOT_REVERTIBLE`.")
  public ShoppingDtos.SessionResponse revert(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID sessionId,
      @PathVariable UUID substitutionId) {
    return mapper.toResponse(substitutions.revert(userId(jwt), sessionId, substitutionId));
  }
}
