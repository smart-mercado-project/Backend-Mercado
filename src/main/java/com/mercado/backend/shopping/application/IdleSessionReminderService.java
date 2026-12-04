package com.mercado.backend.shopping.application;

import com.mercado.backend.notification.application.PushNotificationService;
import com.mercado.backend.notification.application.PushNotificationService.Delivery;
import com.mercado.backend.notification.application.port.PushMessage;
import com.mercado.backend.shopping.config.IdleReminderProperties;
import com.mercado.backend.shopping.model.ShoppingSession;
import com.mercado.backend.shopping.repository.ShoppingSessionRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class IdleSessionReminderService {
  private static final int BATCH_SIZE = 100;
  private static final String TITLE = "Você deixou uma compra em andamento";
  private static final String BODY = "Toque para voltar ao seu carrinho.";

  private final ShoppingSessionRepository sessions;
  private final PushNotificationService notifications;
  private final IdleReminderProperties properties;
  private final Clock clock;

  /** Sends the reminder for every active session idle past the threshold. Returns how many. */
  public int sendDueReminders() {
    Instant now = Instant.now(clock);
    Instant idleBefore = now.minus(Duration.ofHours(properties.hours()));
    int sent = 0;
    for (ShoppingSession session : sessions.findIdle(idleBefore, PageRequest.of(0, BATCH_SIZE))) {
      if (sessions.claimIdleReminder(session.getId(), now, idleBefore) == 0) {
        continue; // another run or instance took it, or the user just came back
      }
      Delivery delivery = notifications.notifyUser(session.getUserId(), message(session.getId()));
      if (delivery.delivered() > 0) {
        sent++;
      } else if (delivery.retryLater()) {
        sessions.releaseIdleReminder(session.getId()); // temporary failure: try again next run
      }
      // otherwise the one attempt is used up and the claim stays
    }
    return sent;
  }

  private PushMessage message(UUID sessionId) {
    String url = properties.urlTemplate().replace("{sessionId}", sessionId.toString());
    return new PushMessage(TITLE, BODY, Map.of("type", "shopping_session_idle", "url", url));
  }
}
