package com.mercado.backend.history.api;

import com.mercado.backend.common.application.InvalidOperationException;
import com.mercado.backend.history.application.ItemHistoryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Purchases")
public class ItemHistoryController {
  private final ItemHistoryService history;
  private final HistoryApiMapper mapper;

  @GetMapping("/api/me/item-history")
  @Operation(
      summary = "Search previously bought items",
      description =
          "Items from the user's completed purchases with the last price paid. `sort=recent` "
              + "(default) orders by last purchase; `sort=frequent` by purchase count. `q` matches "
              + "name or brand, or a barcode prefix when numeric.")
  public HistoryDtos.ItemHistoryResponse find(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(required = false) String q,
      @RequestParam(defaultValue = "recent") String sort,
      @RequestParam(defaultValue = "20") int limit) {
    ItemHistoryService.Sort order;
    try {
      order = ItemHistoryService.Sort.valueOf(sort.strip().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException unknownSort) {
      throw new InvalidOperationException(
          "INVALID_SORT", "Invalid sort", "Use sort=recent or sort=frequent.");
    }
    return new HistoryDtos.ItemHistoryResponse(
        history.find(UUID.fromString(jwt.getSubject()), q, order, limit).stream()
            .map(mapper::toResponse)
            .toList());
  }
}
