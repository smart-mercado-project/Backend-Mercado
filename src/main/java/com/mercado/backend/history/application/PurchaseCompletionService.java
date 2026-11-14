package com.mercado.backend.history.application;

import com.mercado.backend.capture.application.ProduceCatalogService;
import com.mercado.backend.capture.application.ProduceItemView;
import com.mercado.backend.catalog.application.CatalogQueryService;
import com.mercado.backend.catalog.application.SkuView;
import com.mercado.backend.history.model.Purchase;
import com.mercado.backend.history.model.PurchaseLine;
import com.mercado.backend.history.repository.PurchaseLineRepository;
import com.mercado.backend.history.repository.PurchaseRepository;
import com.mercado.backend.pricing.model.PriceObservation;
import com.mercado.backend.pricing.model.PriceSource;
import com.mercado.backend.pricing.repository.PriceObservationRepository;
import com.mercado.backend.shopping.application.CartItemService;
import com.mercado.backend.shopping.application.CartMoneyCalculator;
import com.mercado.backend.shopping.application.CartPricing;
import com.mercado.backend.shopping.application.ShoppingSessionNotActiveException;
import com.mercado.backend.shopping.application.ShoppingSessionService;
import com.mercado.backend.shopping.model.CartItem;
import com.mercado.backend.shopping.model.CartPriceSource;
import com.mercado.backend.shopping.model.ShoppingSession;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Completes a shopping session as one business event: snapshot the active lines into an immutable
 * purchase, record the shopper's catalog prices as private observations, and close the session.
 *
 * <p>Idempotent: completing an already completed session returns its purchase. The session row is
 * locked, so concurrent completions and cart changes run one after another.
 */
@Service
@RequiredArgsConstructor
public class PurchaseCompletionService {
  private final ShoppingSessionService sessions;
  private final CartItemService cartItems;
  private final CartPricing pricing;
  private final CatalogQueryService catalog;
  private final PurchaseRepository purchases;
  private final PurchaseLineRepository lines;
  private final PriceObservationRepository priceObservations;
  private final ProduceCatalogService produceCatalog;
  private final PurchaseViews views;
  private final Clock clock;

  @Transactional
  public Completion complete(UUID userId, UUID sessionId) {
    ShoppingSession session = sessions.lock(userId, sessionId);
    if (session.isCompleted()) {
      Purchase existing = purchases.findBySourceSessionId(session.getId()).orElseThrow();
      return new Completion(
          views.detail(
              existing, lines.findByPurchaseIdOrderByNameSnapshotAscIdAsc(existing.getId())),
          false);
    }
    if (!session.isActive()) {
      throw new ShoppingSessionNotActiveException();
    }
    List<CartItem> active = cartItems.activeItems(session.getId());
    if (active.isEmpty()) {
      throw new EmptyCartException();
    }
    for (CartItem item : active) {
      if (item.getSkuId() != null && catalog.findActiveSku(item.getSkuId()).isEmpty()) {
        throw new UnavailableCatalogItemException(item.getId());
      }
    }

    Instant now = Instant.now(clock);
    List<BigDecimal> lineTotals =
        active.stream().map(item -> pricing.lineTotal(item.details())).toList();
    Purchase purchase =
        purchases.save(
            Purchase.complete(
                userId,
                session.getId(),
                session.getStoreId(),
                session.getCurrency(),
                session.getBudgetAmount(),
                CartMoneyCalculator.purchaseTotal(lineTotals),
                now));

    Map<UUID, SkuView> skus =
        catalog.describe(active.stream().map(CartItem::getSkuId).filter(Objects::nonNull).toList());
    Map<UUID, ProduceItemView> produce =
        produceCatalog.describe(
            active.stream().map(CartItem::getProduceItemId).filter(Objects::nonNull).toList());
    List<PurchaseLine> recorded = new ArrayList<>();
    for (int i = 0; i < active.size(); i++) {
      CartItem item = active.get(i);
      // A catalog line takes its product's category; a produce line, its produce item's.
      SkuView.CategoryView category =
          item.getSkuId() != null
              ? skus.get(item.getSkuId()).category()
              : item.getProduceItemId() != null
                  ? produce.get(item.getProduceItemId()).category()
                  : null;
      recorded.add(
          PurchaseLine.fromCartItem(
              purchase.getId(),
              item,
              lineTotals.get(i),
              category == null ? null : category.id(),
              category == null ? null : category.name(),
              category == null ? null : category.path()));
      if (item.getSkuId() != null) {
        priceObservations.save(
            PriceObservation.recordedByShopper(
                item.getSkuId(),
                session.getStoreId(),
                item.getPriceAmount(),
                item.getPriceBasisQuantity(),
                item.getPriceBasisUnitId(),
                userId,
                now,
                item.getPriceSource() == CartPriceSource.SHELF_LABEL
                    ? PriceSource.OCR_CONFIRMED
                    : PriceSource.USER_INPUT));
      }
    }
    lines.saveAll(recorded);
    session.complete(now);
    return new Completion(
        views.detail(purchase, lines.findByPurchaseIdOrderByNameSnapshotAscIdAsc(purchase.getId())),
        true);
  }

  /** {@code created} is false when the session had already been completed. */
  public record Completion(PurchaseView purchase, boolean created) {}
}
