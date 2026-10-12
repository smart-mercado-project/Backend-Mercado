package com.mercado.backend.planning.api;

import com.mercado.backend.common.api.Decimals;
import com.mercado.backend.planning.application.ShoppingListService;
import com.mercado.backend.planning.application.ShoppingListView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/shopping-lists")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(
    name = "Shopping lists",
    description = "Private reusable plans. Entries may repeat and carry an optional catalog SKU.")
public class ShoppingListController {
  private final ShoppingListService lists;

  @GetMapping
  @Operation(
      summary = "List shopping lists",
      description =
          "Returns the authenticated user's active lists, ordered by most recently updated. Lists are private to their owner.")
  public List<ShoppingListDtos.ListResponse> all(@AuthenticationPrincipal Jwt jwt) {
    return lists.all(userId(jwt)).stream().map(this::response).toList();
  }

  @PostMapping
  @Operation(
      summary = "Create a shopping list",
      description =
          "Creates a private list without items. Items can be added later, and an empty list can still start a shopping session.")
  public ResponseEntity<ShoppingListDtos.ListResponse> create(
      @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ShoppingListDtos.NameRequest request) {
    ShoppingListView view = lists.create(userId(jwt), request.name());
    return ResponseEntity.created(URI.create("/api/shopping-lists/" + view.id()))
        .body(response(view));
  }

  @GetMapping("/{listId}")
  @Operation(
      summary = "Get a shopping list",
      description = "Returns the owner's list and its planned items in their saved display order.")
  public ShoppingListDtos.ListResponse get(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID listId) {
    return response(lists.get(userId(jwt), listId));
  }

  @PatchMapping("/{listId}")
  @Operation(
      summary = "Rename a shopping list",
      description =
          "Changes the list name, including after it has been used. Completed purchases keep the name snapshot from their shopping session.")
  public ShoppingListDtos.ListResponse rename(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID listId,
      @Valid @RequestBody ShoppingListDtos.NameRequest request) {
    return response(lists.rename(userId(jwt), listId, request.name()));
  }

  @DeleteMapping("/{listId}")
  @Operation(
      summary = "Delete a shopping list",
      description =
          "Soft-deletes the owner's list. Deleted lists are omitted from normal list and detail requests; repeating this request is safe.")
  public ResponseEntity<Void> delete(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID listId) {
    lists.delete(userId(jwt), listId);
    return ResponseEntity.noContent().build();
  }

  @PostMapping("/{listId}/items")
  @Operation(
      summary = "Add a planned item",
      description =
          "Adds a generic item or associates it with a catalog SKU using `skuId`. Duplicate entries are allowed. Do not send a barcode or price; planned quantity and unit must be supplied together and are not automatically converted to package quantity.")
  public ShoppingListDtos.ListResponse addItem(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID listId,
      @Valid @RequestBody ShoppingListDtos.ItemRequest request) {
    return response(lists.addItem(userId(jwt), listId, input(request)));
  }

  @PutMapping("/{listId}/items/{itemId}")
  @Operation(
      summary = "Update a planned item",
      description =
          "Replaces the item's planned identity and quantity data. An item may remain generic or be associated with a catalog SKU; planned quantity and unit must be supplied together.")
  public ShoppingListDtos.ListResponse updateItem(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID listId,
      @PathVariable UUID itemId,
      @Valid @RequestBody ShoppingListDtos.ItemRequest request) {
    return response(lists.updateItem(userId(jwt), listId, itemId, input(request)));
  }

  @DeleteMapping("/{listId}/items/{itemId}")
  @Operation(
      summary = "Remove a planned item",
      description = "Removes the item from the list and closes the resulting gap in display order.")
  public ShoppingListDtos.ListResponse removeItem(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID listId, @PathVariable UUID itemId) {
    return response(lists.removeItem(userId(jwt), listId, itemId));
  }

  @PutMapping("/{listId}/items/order")
  @Operation(
      summary = "Reorder shopping list items",
      description =
          "Send every current item ID exactly once in the desired order. The array order becomes the saved display order.")
  public ShoppingListDtos.ListResponse reorder(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID listId,
      @Valid @RequestBody ShoppingListDtos.OrderRequest request) {
    return response(lists.reorder(userId(jwt), listId, request.itemIds()));
  }

  private static ShoppingListService.ItemInput input(ShoppingListDtos.ItemRequest request) {
    return new ShoppingListService.ItemInput(
        request.skuId(),
        request.name(),
        request.brand(),
        request.variant(),
        request.plannedQuantity(),
        request.plannedUnit());
  }

  private ShoppingListDtos.ListResponse response(ShoppingListView view) {
    return new ShoppingListDtos.ListResponse(
        view.id(),
        view.name(),
        view.createdAt(),
        view.updatedAt(),
        view.lastUsedAt(),
        view.items().size(),
        view.items().stream()
            .map(
                item ->
                    new ShoppingListDtos.ItemResponse(
                        item.id(),
                        item.skuId(),
                        item.name(),
                        item.brand(),
                        item.variant(),
                        item.packageQuantity() == null
                            ? null
                            : new ShoppingListDtos.QuantityResponse(
                                Decimals.quantity(item.packageQuantity()), item.packageUnit()),
                        Decimals.quantity(item.plannedQuantity()),
                        item.plannedUnit(),
                        item.position(),
                        item.createdAt(),
                        item.updatedAt()))
            .toList());
  }

  private static UUID userId(Jwt jwt) {
    return UUID.fromString(jwt.getSubject());
  }
}
