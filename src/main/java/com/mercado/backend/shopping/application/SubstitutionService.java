package com.mercado.backend.shopping.application;

import com.mercado.backend.common.application.ResourceConflictException;
import com.mercado.backend.shopping.model.CartItem;
import com.mercado.backend.shopping.model.CartItemSubstitution;
import com.mercado.backend.shopping.model.ShoppingSession;
import com.mercado.backend.shopping.repository.CartItemRepository;
import com.mercado.backend.shopping.repository.CartItemSubstitutionRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Records a shopper's decision to replace one cart line with another. The source becomes REPLACED,
 * the replacement is ACTIVE, and the decision-time estimate is stored; it is not realized savings.
 */
@Service
@RequiredArgsConstructor
public class SubstitutionService {
  private final ShoppingSessionService sessions;
  private final ShoppingSessionViews views;
  private final CartItemService cartItems;
  private final ChecklistService checklist;
  private final CartItemRepository items;
  private final CartItemSubstitutionRepository substitutions;
  private final CartPricing pricing;
  private final Clock clock;

  @Transactional
  public ShoppingSessionView substitute(
      UUID userId, UUID sessionId, UUID sourceItemId, ShoppingCommands.AddCartItem replacement) {
    ShoppingSession session = sessions.lockActive(userId, sessionId);
    CartItem source =
        items
            .findByIdAndShoppingSessionId(sourceItemId, session.getId())
            .filter(CartItem::isActive)
            .orElseThrow(CartItemNotFoundException::new);
    if (replacement.sessionListItemId() != null
        && !replacement.sessionListItemId().equals(source.getSessionListItemId())) {
      throw new ResourceConflictException(
          "SUBSTITUTION_CHECKLIST_LINK_MISMATCH",
          "Checklist link mismatch",
          "A replacement keeps the source cart line's checklist link.");
    }
    Instant now = Instant.now(clock);
    CartItemService.NewLine line = cartItems.resolveLine(replacement);
    CartItem replacementItem =
        items.save(
            CartItem.create(
                null,
                session.getId(),
                source.getSessionListItemId(),
                line.details(),
                line.produceItemId(),
                replacement.entryMethodOrDefault(),
                replacement.priceSourceOrDefault(),
                now));
    cartItems.recordCapture(replacement, line);
    source.replace(now);
    substitutions.save(
        CartItemSubstitution.apply(
            session.getId(),
            source.getId(),
            replacementItem.getId(),
            pricing.lineTotal(source.details()),
            pricing.lineTotal(replacementItem.details()),
            now));
    return views.assemble(session);
  }

  /**
   * Reverts an applied substitution while its replacement is still the active line, restoring the
   * source. A later substitution or removal of the replacement must be undone first.
   */
  @Transactional
  public ShoppingSessionView revert(UUID userId, UUID sessionId, UUID substitutionId) {
    ShoppingSession session = sessions.lockActive(userId, sessionId);
    CartItemSubstitution substitution =
        substitutions
            .findByIdAndShoppingSessionId(substitutionId, session.getId())
            .orElseThrow(SubstitutionNotFoundException::new);
    CartItem replacement = items.findById(substitution.getReplacementCartItemId()).orElseThrow();
    if (!substitution.isApplied() || !replacement.isActive()) {
      throw new SubstitutionNotRevertibleException();
    }
    CartItem source = items.findById(substitution.getSourceCartItemId()).orElseThrow();
    if (source.getSessionListItemId() != null) {
      checklist.requireLinkable(sessionId, source.getSessionListItemId());
    }
    Instant now = Instant.now(clock);
    replacement.remove(now);
    source.restore(now);
    substitution.revert(now);
    return views.assemble(session);
  }
}
