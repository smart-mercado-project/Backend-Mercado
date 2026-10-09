package com.mercado.backend.shopping.application;

import com.mercado.backend.catalog.application.SkuView;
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
    Instant startedAt,
    Instant completedAt,
    List<CartItemView> items,
    List<SubstitutionView> substitutions,
    CartSummaryView summary) {

  public record CartItemView(
      UUID id,
      UUID skuId,
      String name,
      String brand,
      String variant,
      BigDecimal packageQuantity,
      String packageUnitCode,
      BigDecimal quantity,
      String unitCode,
      BigDecimal priceAmount,
      String priceUnitCode,
      BigDecimal lineTotal,
      CartPricing.ComparablePrice comparablePrice,
      SkuView.ExternalSourceView source,
      boolean contributedByShoppers,
      Instant addedAt,
      Instant updatedAt) {}

  public record SubstitutionView(
      UUID id,
      UUID sourceItemId,
      UUID replacementItemId,
      BigDecimal originalTotalAmount,
      BigDecimal replacementTotalAmount,
      BigDecimal estimatedSavingsAmount,
      Instant appliedAt) {}
}
