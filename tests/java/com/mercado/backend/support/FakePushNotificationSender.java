package com.mercado.backend.support;

import com.mercado.backend.notification.application.port.PushMessage;
import com.mercado.backend.notification.application.port.PushNotificationSender;
import com.mercado.backend.notification.application.port.PushSendResult;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

public class FakePushNotificationSender implements PushNotificationSender {
  public record Sent(String token, PushMessage message) {}

  private final List<Sent> sent = new CopyOnWriteArrayList<>();
  private final Map<String, PushSendResult> nextFailures = new ConcurrentHashMap<>();

  @Override
  public PushSendResult send(String token, PushMessage message) {
    PushSendResult failure = nextFailures.remove(token);
    if (failure != null) {
      return failure;
    }
    sent.add(new Sent(token, message));
    return PushSendResult.SENT;
  }

  public List<Sent> sentTo(String token) {
    return sent.stream().filter(s -> s.token().equals(token)).toList();
  }

  /** Makes the next send to this token fail with the given result instead of being sent. */
  public void failNextSend(String token, PushSendResult result) {
    nextFailures.put(token, result);
  }
}
