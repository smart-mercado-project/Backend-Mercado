package com.mercado.backend.history.api;

import com.mercado.backend.common.api.ApiProblemDetail;
import com.mercado.backend.history.application.PurchaseCompletionService;
import com.mercado.backend.history.application.PurchaseHistorySummaryService;
import com.mercado.backend.history.application.PurchaseQueryService;
import com.mercado.backend.history.application.PurchaseSpendingSeriesService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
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
@Tag(
    name = "Purchases",
    description =
        "Completing a shopping session, digital receipts, and the Smart History overview.")
public class PurchaseController {
  private final PurchaseCompletionService completion;
  private final PurchaseQueryService purchases;
  private final PurchaseHistorySummaryService summaries;
  private final PurchaseSpendingSeriesService spendingSeries;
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
  @Operation(
      summary = "List purchases (digital receipts)",
      description =
          "Returns the authenticated user's finalized purchases ordered from most recent to oldest "
              + "with derived totals, budget result, and category composition; individual lines "
              + "are omitted. Optionally filter by a preset `period` (`7D`, `30D`, `3M`, `6M`, "
              + "`1Y`) or explicit `from` and `to` ISO-8601 dates/timestamps.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Page of finalized purchases."),
    @ApiResponse(
        responseCode = "400",
        description = "`INVALID_PERIOD` when period or date parameters are invalid.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class))),
    @ApiResponse(responseCode = "401", description = "Missing or invalid bearer access token.")
  })
  public HistoryDtos.PurchasePageResponse list(
      @AuthenticationPrincipal Jwt jwt,
      @Parameter(
              description = "Preset time window (`7D`, `30D`, `3M`, `6M`, or `1Y`).",
              schema = @Schema(allowableValues = {"7D", "30D", "3M", "6M", "1Y"}))
          @RequestParam(required = false)
          String period,
      @Parameter(
              description =
                  "Explicit start date (`YYYY-MM-DD`, UTC start of day) or ISO-8601 timestamp; "
                      + "must be paired with `to`.",
              example = "2026-10-01")
          @RequestParam(required = false)
          String from,
      @Parameter(
              description =
                  "Explicit end date (`YYYY-MM-DD`, UTC end of day) or ISO-8601 timestamp; "
                      + "must be paired with `from`.",
              example = "2026-10-31")
          @RequestParam(required = false)
          String to,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    PurchaseQueryService.PurchasePage result =
        purchases.list(userId(jwt), period, from, to, page, size);
    return new HistoryDtos.PurchasePageResponse(
        result.items().stream().map(mapper::toResponse).toList(),
        result.page(),
        result.size(),
        result.total());
  }

  @GetMapping("/api/purchases/summary")
  @Operation(
      summary = "Get purchase history summary",
      description =
          "Returns Smart History overview metrics for the authenticated user over a period "
              + "(defaults to `30D` when omitted): total spent, change against the previous period "
              + "of the same length, average per purchase, purchase count, total items, a 6-month "
              + "UTC spending series, and rule-based insights. Empty periods return zeros.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Summary computed."),
    @ApiResponse(
        responseCode = "400",
        description = "`INVALID_PERIOD` when period or date parameters are invalid.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class))),
    @ApiResponse(responseCode = "401", description = "Missing or invalid bearer access token.")
  })
  public HistoryDtos.PurchaseHistorySummaryResponse summary(
      @AuthenticationPrincipal Jwt jwt,
      @Parameter(
              description =
                  "Preset time window (`7D`, `30D`, `3M`, `6M`, or `1Y`). Defaults to `30D` when "
                      + "`period`, `from`, and `to` are omitted.",
              schema = @Schema(allowableValues = {"7D", "30D", "3M", "6M", "1Y"}))
          @RequestParam(required = false)
          String period,
      @Parameter(
              description =
                  "Explicit start date (`YYYY-MM-DD`, UTC start of day) or ISO-8601 timestamp; "
                      + "must be paired with `to`.",
              example = "2026-10-01")
          @RequestParam(required = false)
          String from,
      @Parameter(
              description =
                  "Explicit end date (`YYYY-MM-DD`, UTC end of day) or ISO-8601 timestamp; "
                      + "must be paired with `from`.",
              example = "2026-10-31")
          @RequestParam(required = false)
          String to) {
    return mapper.toResponse(summaries.summarize(userId(jwt), period, from, to));
  }

  @GetMapping("/api/purchases/spending-series")
  @Operation(
      summary = "Get spending series for the Smart History chart",
      description =
          "Returns an adaptive spending-over-time series for the authenticated user over a period "
              + "(defaults to `30D` when omitted) or custom `from`/`to` dates. Granularity is "
              + "chosen automatically by the server (`DAY` up to 14 days, `WEEK` Monday–Sunday for "
              + "15–120 days, `MONTH` over 120 days) in the application time zone (`America/Recife` "
              + "by default). Every bucket in the range is returned, zero-filled when empty, and "
              + "`totalSpent` matches `GET /api/purchases/summary` for the same range.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Spending series computed."),
    @ApiResponse(
        responseCode = "400",
        description =
            "`INVALID_PERIOD` when period or date parameters are invalid or produce more than "
                + "60 buckets.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class))),
    @ApiResponse(responseCode = "401", description = "Missing or invalid bearer access token.")
  })
  public HistoryDtos.SpendingSeriesResponse spendingSeries(
      @AuthenticationPrincipal Jwt jwt,
      @Parameter(
              description =
                  "Preset time window (`7D`, `30D`, `3M`, `6M`, or `1Y`). Defaults to `30D` when "
                      + "`period`, `from`, and `to` are omitted.",
              schema = @Schema(allowableValues = {"7D", "30D", "3M", "6M", "1Y"}))
          @RequestParam(required = false)
          String period,
      @Parameter(
              description =
                  "Explicit start date (`YYYY-MM-DD`, in the application time zone) or ISO-8601 "
                      + "timestamp; must be paired with `to`.",
              example = "2026-08-11")
          @RequestParam(required = false)
          String from,
      @Parameter(
              description =
                  "Explicit end date (`YYYY-MM-DD`, in the application time zone) or ISO-8601 "
                      + "timestamp; must be paired with `from`.",
              example = "2026-11-10")
          @RequestParam(required = false)
          String to) {
    return mapper.toResponse(spendingSeries.series(userId(jwt), period, from, to));
  }

  @GetMapping("/api/purchases/{purchaseId}")
  @Operation(
      summary = "Get a purchase receipt",
      description =
          "Returns purchase lines, derived receipt totals, budget result, category composition, "
              + "and the final manual checklist snapshot from the completed session.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Purchase receipt returned."),
    @ApiResponse(responseCode = "401", description = "Missing or invalid bearer access token."),
    @ApiResponse(
        responseCode = "404",
        description =
            "`PURCHASE_NOT_FOUND` when the purchase does not exist or belongs to another user.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class)))
  })
  public HistoryDtos.PurchaseResponse get(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID purchaseId) {
    return mapper.toResponse(purchases.get(userId(jwt), purchaseId));
  }

  static UUID userId(Jwt jwt) {
    return UUID.fromString(jwt.getSubject());
  }
}
