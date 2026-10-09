package com.mercado.backend.shopping.application;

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
  private final CatalogQueryService catalog;
  private final CartPricing pricing;
  private final MeasurementUnitCatalog units;

  public ShoppingSessionView assemble(ShoppingSession session) {
    List<CartItem> active =
        items.findByShoppingSessionIdAndStatusOrderByAddedAtAscIdAsc(
            session.getId(), CartItemStatus.ACTIVE);
    Map<UUID, SkuView> skus =
        catalog.describe(active.stream().map(CartItem::getSkuId).filter(Objects::nonNull).toList());

    List<ShoppingSessionView.CartItemView> lines = new ArrayList<>();
    List<BigDecimal> totals = new ArrayList<>();
    for (CartItem item : active) {
      BigDecimal lineTotal = pricing.lineTotal(item.details());
      totals.add(lineTotal);
      lines.add(
          itemView(item, lineTotal, item.getSkuId() == null ? null : skus.get(item.getSkuId())));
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
        session.getStartedAt(),
        session.getCompletedAt(),
        lines,
        applied,
        pricing.summarize(session.getBudgetAmount(), totals));
  }

  private ShoppingSessionView.CartItemView itemView(
      CartItem item, BigDecimal lineTotal, SkuView sku) {
    CartItemDetails details = item.details();
    return new ShoppingSessionView.CartItemView(
        item.getId(),
        item.getSkuId(),
        details.name(),
        details.brand(),
        details.variant(),
        details.packageQuantity(),
        details.packageUnitId() == null ? null : units.byId(details.packageUnitId()).code(),
        details.quantity(),
        units.byId(details.quantityUnitId()).code(),
        details.priceAmount(),
        units.byId(details.priceUnitId()).code(),
        lineTotal,
        pricing.comparablePrice(details).orElse(null),
        sku == null ? null : sku.source(),
        sku != null && sku.contributedByShopper(),
        item.getAddedAt(),
        item.getUpdatedAt());
  }
}
