package com.mercado.backend.notification.application.port;

/** Sends one push notification to one device token. Never throws for delivery problems. */
public interface PushNotificationSender {
  PushSendResult send(String token, PushMessage message);
}
