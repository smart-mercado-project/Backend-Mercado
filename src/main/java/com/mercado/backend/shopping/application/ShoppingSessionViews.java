package com.mercado.backend.shopping.application;

import com.mercado.backend.capture.application.ProduceCatalogService;
import com.mercado.backend.capture.application.ProduceItemView;
import com.mercado.backend.catalog.application.CatalogQueryService;
import com.mercado.backend.catalog.application.SkuView;
import com.mercado.backend.measurement.application.MeasurementUnitCatalog;
import com.mercado.backend.shopping.model.CartItem;
import com.mercado.backend.shopping.model.CartItemDetails;
import com.mercado.backend.shopping.model.CartItemStatus;
import com.mercado.backend.shopping.model.ShoppingSession;
import com.mercado.backend.shopping.model.SubstitutionStatus;
import com.mercado.backend.shopping.repository.CartItemRepository;
import com.mercado.backend.shopping.repository.CartItemSubstitutionRepository;
import com.mercado.backend.shopping.repository.SessionListItemRepository;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Builds the session response with its active lines and server-calculated totals. */
@Component
@RequiredArgsConstructor
public class ShoppingSessionViews {
  private final CartItemRepository items;
  private final CartItemSubstitutionRepository substitutions;
  private final SessionListItemRepository checklist;
  private final CatalogQueryService catalog;
  private final ProduceCatalogService produceCatalog;
  private final CartPricing pricing;
  private final MeasurementUnitCatalog units;

  public ShoppingSessionView assemble(ShoppingSession session) {
    List<CartItem> active =
        items.findByShoppingSessionIdAndStatusOrderByAddedAtAscIdAsc(
            session.getId(), CartItemStatus.ACTIVE);
    Map<UUID, SkuView> skus =
        catalog.describe(active.stream().map(CartItem::getSkuId).filter(Objects::nonNull).toList());
    Map<UUID, ProduceItemView> produce =
        produceCatalog.describe(
            active.stream().map(CartItem::getProduceItemId).filter(Objects::nonNull).toList());

    List<ShoppingSessionView.CartItemView> lines = new ArrayList<>();
    List<BigDecimal> totals = new ArrayList<>();
    for (CartItem item : active) {
      BigDecimal lineTotal = pricing.lineTotal(item.details());
      totals.add(lineTotal);
      lines.add(
          itemView(
              item,
              lineTotal,
              item.getSkuId() == null ? null : skus.get(item.getSkuId()),
              item.getProduceItemId() == null ? null : produce.get(item.getProduceItemId())));
    }
    List<ShoppingSessionView.SubstitutionView> applied =
        substitutions
            .findByShoppingSessionIdAndStatusOrderByAppliedAtAsc(
                session.getId(), SubstitutionStatus.APPLIED)
            .stream()
            .map(
                substitution ->
                    new ShoppingSessionView.SubstitutionView(
                        substitution.getId(),
                        substitution.getSourceCartItemId(),
                        substitution.getReplacementCartItemId(),
                        substitution.getOriginalTotalAmount(),
                        substitution.getReplacementTotalAmount(),
                        substitution.getEstimatedSavingsAmount(),
                        substitution.getAppliedAt()))
            .toList();
    return new ShoppingSessionView(
        session.getId(),
        session.getStatus(),
        session.getCurrency(),
        session.getBudgetAmount(),
        session.getShoppingListId(),
        session.getShoppingListNameSnapshot(),
        session.getStartedAt(),
        session.getCompletedAt(),
        lines,
        checklist
            .findByShoppingSessionIdOrderByPositionIndexSnapshotAscIdAsc(session.getId())
            .stream()
            .map(
                item ->
                    new ShoppingSessionView.ChecklistItemView(
                        item.getId(),
                        item.getShoppingListItemId(),
                        item.getSkuIdSnapshot(),
                        item.getNameSnapshot(),
                        item.getBrandSnapshot(),
                        item.getVariantSnapshot(),
                        item.getPackageQuantitySnapshot(),
                        item.getPackageUnitIdSnapshot() == null
                            ? null
                            : units.byId(item.getPackageUnitIdSnapshot()).code(),
                        item.getPlannedQuantitySnapshot(),
                        item.getPlannedUnitIdSnapshot() == null
                            ? null
                            : units.byId(item.getPlannedUnitIdSnapshot()).code(),
                        item.getPositionIndexSnapshot(),
                        item.getChecklistStatus().name(),
                        active.stream()
                            .filter(cart -> item.getId().equals(cart.getSessionListItemId()))
                            .map(CartItem::getId)
                            .toList()))
            .toList(),
        applied,
        pricing.summarize(session.getBudgetAmount(), totals));
  }

  private ShoppingSessionView.CartItemView itemView(
      CartItem item, BigDecimal lineTotal, SkuView sku, ProduceItemView produce) {
    CartItemDetails details = item.details();
    return new ShoppingSessionView.CartItemView(
        item.getId(),
        item.getSkuId(),
        item.getSessionListItemId(),
        details.name(),
        details.brand(),
        details.variant(),
        details.packageQuantity(),
        details.packageUnitId() == null ? null : units.byId(details.packageUnitId()).code(),
        details.quantity(),
        units.byId(details.quantityUnitId()).code(),
        details.priceAmount(),
        units.byId(details.priceUnitId()).code(),
        item.getEntryMethod(),
        item.getPriceSource(),
        lineTotal,
        pricing.comparablePrice(details).orElse(null),
        sku == null ? null : sku.source(),
        produce,
        sku != null && sku.contributedByShopper(),
        item.getAddedAt(),
        item.getUpdatedAt());
  }
}
