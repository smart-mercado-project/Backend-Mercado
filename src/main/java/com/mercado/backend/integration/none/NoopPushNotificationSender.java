package com.mercado.backend.integration.none;

import com.mercado.backend.notification.application.port.PushMessage;
import com.mercado.backend.notification.application.port.PushNotificationSender;
import com.mercado.backend.notification.application.port.PushSendResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@ConditionalOnProperty(name = "app.push.provider", havingValue = "none", matchIfMissing = true)
public class NoopPushNotificationSender implements PushNotificationSender {
  @Override
  public PushSendResult send(String token, PushMessage message) {
    log.info("[PUSH=none] Notification not sent (no provider configured): {}", message.title());
    return PushSendResult.SENT;
  }
}
