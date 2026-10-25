package com.mercado.backend.planning.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class ShoppingListDtos {
  private ShoppingListDtos() {}

  public record NameRequest(@NotBlank @Size(max = 160) String name) {}

  @Schema(
      description =
          "Generic planned item or an exact catalog SKU. No barcode or price is stored here.")
  public record ItemRequest(
      UUID skuId,
      @Size(max = 200) String name,
      @Size(max = 120) String brand,
      @Size(max = 160) String variant,
      @DecimalMin(value = "0", inclusive = false) @Digits(integer = 12, fraction = 6)
          BigDecimal plannedQuantity,
      @Size(max = 32) String plannedUnit) {}

  public record OrderRequest(@NotNull List<@NotNull UUID> itemIds) {}

  public record ListResponse(
      UUID id,
      String name,
      Instant createdAt,
      Instant updatedAt,
      Instant lastUsedAt,
      int itemCount,
      List<ItemResponse> items) {}

  public record ItemResponse(
      UUID id,
      UUID skuId,
      String name,
      String brand,
      String variant,
      QuantityResponse packageContent,
      String plannedQuantity,
      String plannedUnit,
      int position,
      Instant createdAt,
      Instant updatedAt) {}

  public record QuantityResponse(String quantity, String unit) {}
}
