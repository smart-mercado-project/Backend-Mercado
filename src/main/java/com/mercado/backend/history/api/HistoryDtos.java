package com.mercado.backend.history.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class HistoryDtos {
  private HistoryDtos() {}

  @Schema(
      name = "Purchase",
      description =
          "Immutable record of a completed shopping session. `remainingAmount` is budget minus "
              + "total at completion; it is not savings.")
  public record PurchaseResponse(
      UUID id,
      UUID sessionId,
      Instant completedAt,
      @Schema(example = "BRL") String currency,
      @Schema(example = "200.50") String budgetAmount,
      @Schema(example = "111.20") String totalAmount,
      @Schema(example = "89.30") String remainingAmount,
      @Schema(example = "2") int lineCount,
      @Schema(description = "Present when a single purchase is requested.")
          List<LineResponse> lines) {}

  @Schema(name = "PurchaseLine")
  public record LineResponse(
      UUID skuId,
      String name,
      String brand,
      String variant,
      QuantityResponse packageContent,
      @Schema(example = "4") String quantity,
      @Schema(example = "PACKAGE") String unit,
      @Schema(example = "13.90") String priceAmount,
      @Schema(example = "PACKAGE") String priceUnit,
      @Schema(example = "55.60") String lineTotal,
      @Schema(example = "Coffee & Tea") String categoryName,
      @Schema(example = "Pantry > Coffee & Tea") String categoryPath) {}

  @Schema(name = "PurchasePage")
  public record PurchasePageResponse(
      List<PurchaseResponse> items, int page, int size, long total) {}

  @Schema(name = "PurchaseQuantity")
  public record QuantityResponse(
      @Schema(example = "500") String quantity, @Schema(example = "G") String unit) {}

  @Schema(
      name = "HistoryItem",
      description =
          "An item bought before with the last price paid. Show the price as a dated reference "
              + "and ask the shopper to confirm the shelf price.")
  public record HistoryItemResponse(
      UUID skuId,
      String name,
      String brand,
      String variant,
      QuantityResponse packageContent,
      LastPriceResponse lastPrice,
      @Schema(example = "3") long timesPurchased,
      Instant lastPurchasedAt) {}

  @Schema(name = "LastPrice")
  public record LastPriceResponse(
      @Schema(example = "13.90") String amount,
      @Schema(example = "PACKAGE") String unit,
      Instant observedAt) {}

  @Schema(name = "ItemHistory")
  public record ItemHistoryResponse(List<HistoryItemResponse> items) {}
}
