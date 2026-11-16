package com.mercado.backend.shopping.api;

import com.mercado.backend.capture.application.CaptureFeedback;
import com.mercado.backend.catalog.application.SkuView;
import com.mercado.backend.common.api.Decimals;
import com.mercado.backend.shopping.application.ShoppingCommands;
import com.mercado.backend.shopping.application.ShoppingSessionView;
import com.mercado.backend.shopping.model.CartPriceSource;
import com.mercado.backend.shopping.model.EntryMethod;
import org.springframework.stereotype.Component;

@Component
public class ShoppingApiMapper {
  public ShoppingCommands.StartShoppingSession toCommand(ShoppingDtos.StartSessionRequest request) {
    return new ShoppingCommands.StartShoppingSession(
        request.id(), request.budgetAmount(), request.shoppingListId());
  }

  public ShoppingCommands.ChangeBudget toCommand(ShoppingDtos.UpdateSessionRequest request) {
    return new ShoppingCommands.ChangeBudget(
        request.isBudgetAmountPresent(), request.getBudgetAmount());
  }

  public ShoppingCommands.AddCartItem toCommand(ShoppingDtos.AddCartItemRequest request) {
    return new ShoppingCommands.AddCartItem(
        request.id(),
        request.skuId(),
        request.barcode(),
        request.sessionListItemId(),
        request.name(),
        request.brand(),
        request.variant(),
        toCommand(request.packageContent()),
        request.quantity(),
        request.unit(),
        request.priceAmount(),
        request.priceUnit(),
        request.entryMethod() == null ? null : EntryMethod.valueOf(request.entryMethod()),
        priceSource(request.priceSource()),
        request.produceSlug(),
        toCommand(request.captureFeedback()));
  }

  private CaptureFeedback toCommand(ShoppingDtos.CaptureFeedbackRequest feedback) {
    return feedback == null
        ? null
        : new CaptureFeedback(
            feedback.modelVersion(), feedback.suggestedLabel(), feedback.confidence());
  }

  public ShoppingCommands.UpdateCartItem toCommand(ShoppingDtos.UpdateCartItemRequest request) {
    return new ShoppingCommands.UpdateCartItem(
        request.name(),
        request.brand(),
        request.variant(),
        toCommand(request.packageContent()),
        request.quantity(),
        request.unit(),
        request.priceAmount(),
        request.priceUnit(),
        priceSource(request.priceSource()),
        request.produceSlug());
  }

  public ShoppingDtos.SessionResponse toResponse(ShoppingSessionView view) {
    return new ShoppingDtos.SessionResponse(
        view.id(),
        view.status().name(),
        view.currency(),
        Decimals.money(view.budgetAmount()),
        view.shoppingListId(),
        view.shoppingListName(),
        view.startedAt(),
        view.completedAt(),
        view.items().stream().map(this::toResponse).toList(),
        view.checklist().stream().map(this::toResponse).toList(),
        view.substitutions().stream().map(this::toResponse).toList(),
        new ShoppingDtos.SummaryResponse(
            view.summary().itemCount(),
            Decimals.money(view.summary().totalAmount()),
            Decimals.money(view.summary().remainingAmount()),
            view.summary().budgetUsedPercent(),
            view.summary().overBudget()));
  }

  /** Values were checked against the allowed list by Bean Validation. */
  private static CartPriceSource priceSource(String value) {
    return value == null ? null : CartPriceSource.valueOf(value);
  }

  private ShoppingCommands.PackageContent toCommand(ShoppingDtos.PackageContentRequest content) {
    return content == null
        ? null
        : new ShoppingCommands.PackageContent(content.quantity(), content.unit());
  }

  private ShoppingDtos.CartItemResponse toResponse(ShoppingSessionView.CartItemView item) {
    return new ShoppingDtos.CartItemResponse(
        item.id(),
        item.skuId(),
        item.sessionListItemId(),
        item.name(),
        item.brand(),
        item.variant(),
        item.packageQuantity() == null
            ? null
            : new ShoppingDtos.QuantityResponse(
                Decimals.quantity(item.packageQuantity()), item.packageUnitCode()),
        Decimals.quantity(item.quantity()),
        item.unitCode(),
        Decimals.money(item.priceAmount()),
        item.priceUnitCode(),
        item.entryMethod().name(),
        item.priceSource().name(),
        Decimals.money(item.lineTotal()),
        item.comparablePrice() == null
            ? null
            : new ShoppingDtos.PriceResponse(
                Decimals.money(item.comparablePrice().amount()), item.comparablePrice().unitCode()),
        toResponse(item.source()),
        item.produce() == null
            ? null
            : new ShoppingDtos.ProduceResponse(
                item.produce().slug(), item.produce().name(), item.produce().species()),
        item.skuId() == null ? null : item.contributedByShoppers(),
        item.addedAt(),
        item.updatedAt());
  }

  private ShoppingDtos.ChecklistItemResponse toResponse(
      ShoppingSessionView.ChecklistItemView item) {
    return new ShoppingDtos.ChecklistItemResponse(
        item.id(),
        item.sourceListItemId(),
        item.skuId(),
        item.name(),
        item.brand(),
        item.variant(),
        item.packageQuantity() == null
            ? null
            : new ShoppingDtos.QuantityResponse(
                Decimals.quantity(item.packageQuantity()), item.packageUnitCode()),
        Decimals.quantity(item.plannedQuantity()),
        item.plannedUnitCode(),
        item.position(),
        item.status(),
        item.activeCartItemIds());
  }

  private ShoppingDtos.SourceResponse toResponse(SkuView.ExternalSourceView source) {
    return source == null
        ? null
        : new ShoppingDtos.SourceResponse(
            source.code(),
            source.displayName(),
            source.licenseName(),
            source.licenseUrl(),
            source.attributionUrl());
  }

  private ShoppingDtos.SubstitutionResponse toResponse(
      ShoppingSessionView.SubstitutionView substitution) {
    return new ShoppingDtos.SubstitutionResponse(
        substitution.id(),
        substitution.sourceItemId(),
        substitution.replacementItemId(),
        Decimals.money(substitution.originalTotalAmount()),
        Decimals.money(substitution.replacementTotalAmount()),
        Decimals.money(substitution.estimatedSavingsAmount()),
        substitution.appliedAt());
  }
}
