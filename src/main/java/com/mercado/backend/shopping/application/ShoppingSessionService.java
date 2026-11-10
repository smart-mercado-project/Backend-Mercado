package com.mercado.backend.shopping.application;

import com.mercado.backend.planning.application.ShoppingListService;
import com.mercado.backend.planning.model.ShoppingList;
import com.mercado.backend.shopping.model.SessionListItem;
import com.mercado.backend.shopping.model.ShoppingSession;
import com.mercado.backend.shopping.model.ShoppingSessionStatus;
import com.mercado.backend.shopping.repository.SessionListItemRepository;
import com.mercado.backend.shopping.repository.ShoppingSessionRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ShoppingSessionService {
  private final ShoppingSessionRepository sessions;
  private final ShoppingSessionViews views;
  private final ShoppingListService lists;
  private final SessionListItemRepository checklist;
  private final Clock clock;

  @Transactional
  public ShoppingSessionView start(UUID userId, ShoppingCommands.StartShoppingSession command) {
    if (sessions.findFirstByUserIdAndStatus(userId, ShoppingSessionStatus.ACTIVE).isPresent()) {
      throw new ActiveShoppingSessionExistsException();
    }
    ShoppingList list =
        command.shoppingListId() == null ? null : lists.lock(userId, command.shoppingListId());
    Instant now = Instant.now(clock);
    ShoppingSession session =
        ShoppingSession.start(
            userId,
            command.budgetAmount(),
            list == null ? null : list.getId(),
            list == null ? null : list.getName(),
            now);
    try {
      sessions.saveAndFlush(session);
    } catch (DataIntegrityViolationException concurrentStart) {
      // The partial unique index allows one ACTIVE session per user.
      throw new ActiveShoppingSessionExistsException();
    }
    if (list != null) {
      checklist.saveAll(
          lists.sourceItems(list.getId()).stream()
              .map(item -> SessionListItem.copy(session.getId(), item, now))
              .toList());
      list.used(now);
    }
    return views.assemble(session);
  }

  @Transactional(readOnly = true)
  public ShoppingSessionView getActive(UUID userId) {
    return sessions
        .findFirstByUserIdAndStatus(userId, ShoppingSessionStatus.ACTIVE)
        .map(views::assemble)
        .orElseThrow(NoActiveShoppingSessionException::new);
  }

  @Transactional(readOnly = true)
  public ShoppingSessionView get(UUID userId, UUID sessionId) {
    return views.assemble(
        sessions
            .findByIdAndUserId(sessionId, userId)
            .orElseThrow(ShoppingSessionNotFoundException::new));
  }

  @Transactional
  public ShoppingSessionView changeBudget(
      UUID userId, UUID sessionId, ShoppingCommands.ChangeBudget command) {
    ShoppingSession session = lockActive(userId, sessionId);
    if (command.budgetPresent()) {
      session.changeBudget(command.budgetAmount());
    }
    return views.assemble(session);
  }

  @Transactional
  public ShoppingSessionView cancel(UUID userId, UUID sessionId) {
    ShoppingSession session = lockActive(userId, sessionId);
    session.cancel();
    return views.assemble(session);
  }

  /**
   * Locks the user's session for a change. Fails with 404 when it does not belong to the user and
   * with 409 when it is no longer active.
   */
  @Transactional
  public ShoppingSession lockActive(UUID userId, UUID sessionId) {
    ShoppingSession session = lock(userId, sessionId);
    if (!session.isActive()) {
      throw new ShoppingSessionNotActiveException();
    }
    session.touch(Instant.now(clock));
    return session;
  }

  /** Locks the user's session whatever its status. */
  @Transactional
  public ShoppingSession lock(UUID userId, UUID sessionId) {
    return sessions
        .lockByIdAndUserId(sessionId, userId)
        .orElseThrow(ShoppingSessionNotFoundException::new);
  }
}
