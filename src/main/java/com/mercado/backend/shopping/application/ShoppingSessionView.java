package com.mercado.backend.shopping.application;

import com.mercado.backend.capture.application.ProduceItemView;
import com.mercado.backend.catalog.application.SkuView;
import com.mercado.backend.shopping.model.CartPriceSource;
import com.mercado.backend.shopping.model.EntryMethod;
import com.mercado.backend.shopping.model.ShoppingSessionStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ShoppingSessionView(
    UUID id,
    ShoppingSessionStatus status,
    String currency,
    BigDecimal budgetAmount,
    UUID shoppingListId,
    String shoppingListName,
    Instant startedAt,
    Instant completedAt,
    List<CartItemView> items,
    List<ChecklistItemView> checklist,
    List<SubstitutionView> substitutions,
    CartSummaryView summary) {

  public record CartItemView(
      UUID id,
      UUID skuId,
      UUID sessionListItemId,
      String name,
      String brand,
      String variant,
      BigDecimal packageQuantity,
      String packageUnitCode,
      BigDecimal quantity,
      String unitCode,
      BigDecimal priceAmount,
      String priceUnitCode,
      EntryMethod entryMethod,
      CartPriceSource priceSource,
      BigDecimal lineTotal,
      CartPricing.ComparablePrice comparablePrice,
      SkuView.ExternalSourceView source,
      ProduceItemView produce,
      boolean contributedByShoppers,
      Instant addedAt,
      Instant updatedAt) {}

  public record ChecklistItemView(
      UUID id,
      UUID sourceListItemId,
      UUID skuId,
      String name,
      String brand,
      String variant,
      BigDecimal packageQuantity,
      String packageUnitCode,
      BigDecimal plannedQuantity,
      String plannedUnitCode,
      int position,
      String status,
      List<UUID> activeCartItemIds) {}

  public record SubstitutionView(
      UUID id,
      UUID sourceItemId,
      UUID replacementItemId,
      BigDecimal originalTotalAmount,
      BigDecimal replacementTotalAmount,
      BigDecimal estimatedSavingsAmount,
      Instant appliedAt) {}
}
