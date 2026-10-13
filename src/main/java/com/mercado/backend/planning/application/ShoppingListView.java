package com.mercado.backend.planning.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ShoppingListView(
    UUID id,
    String name,
    Instant createdAt,
    Instant updatedAt,
    Instant lastUsedAt,
    List<Item> items) {
  public record Item(
      UUID id,
      UUID skuId,
      String name,
      String brand,
      String variant,
      BigDecimal packageQuantity,
      String packageUnit,
      BigDecimal plannedQuantity,
      String plannedUnit,
      int position,
      Instant createdAt,
      Instant updatedAt) {}
}
