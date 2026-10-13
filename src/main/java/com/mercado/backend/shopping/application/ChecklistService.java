package com.mercado.backend.shopping.application;

import com.mercado.backend.common.application.ResourceConflictException;
import com.mercado.backend.common.application.ResourceNotFoundException;
import com.mercado.backend.shopping.model.ChecklistStatus;
import com.mercado.backend.shopping.model.SessionListItem;
import com.mercado.backend.shopping.model.ShoppingSession;
import com.mercado.backend.shopping.repository.CartItemRepository;
import com.mercado.backend.shopping.repository.SessionListItemRepository;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ChecklistService {
  private final ShoppingSessionService sessions;
  private final SessionListItemRepository checklist;
  private final CartItemRepository cartItems;
  private final ShoppingSessionViews views;

  @Transactional
  public ShoppingSessionView changeStatus(
      UUID userId, UUID sessionId, UUID itemId, ChecklistStatus status) {
    ShoppingSession session = sessions.lockActive(userId, sessionId);
    SessionListItem item = find(sessionId, itemId);
    if (status == ChecklistStatus.SKIPPED
        && cartItems.existsBySessionListItemIdAndStatus(
            itemId, com.mercado.backend.shopping.model.CartItemStatus.ACTIVE)) {
      throw new ResourceConflictException(
          "CHECKLIST_ITEM_HAS_ACTIVE_CART_ITEMS",
          "Checklist item has active cart items",
          "Remove or unlink its cart lines before skipping it.");
    }
    item.status(status);
    return views.assemble(session);
  }

  public SessionListItem requireLinkable(UUID sessionId, UUID itemId) {
    SessionListItem item = find(sessionId, itemId);
    if (item.getChecklistStatus() == ChecklistStatus.SKIPPED) {
      throw new ResourceConflictException(
          "CHECKLIST_ITEM_SKIPPED",
          "Checklist item is skipped",
          "Restore the checklist item before linking a cart line.");
    }
    return item;
  }

  private SessionListItem find(UUID sessionId, UUID itemId) {
    return checklist
        .findByIdAndShoppingSessionId(itemId, sessionId)
        .orElseThrow(
            () ->
                new ResourceNotFoundException(
                    "CHECKLIST_ITEM_NOT_FOUND",
                    "Checklist item not found",
                    "The checklist item does not belong to this session."));
  }
}
