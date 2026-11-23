package com.mercado.backend.integration.firebase;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.AndroidConfig;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.Message;
import com.google.firebase.messaging.MessagingErrorCode;
import com.google.firebase.messaging.Notification;
import com.mercado.backend.notification.application.port.PushMessage;
import com.mercado.backend.notification.application.port.PushNotificationSender;
import com.mercado.backend.notification.application.port.PushSendResult;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Sends push notifications through Firebase Cloud Messaging. Active only with {@code
 * app.push.provider=firebase}; the default provider does nothing, so CI and local runs need no
 * credentials. Starting with this provider and with missing or malformed credentials fails the
 * application at startup, on purpose: a notifier that silently sends nothing is harder to find than
 * a failed deploy. Credentials that parse but are revoked or lack permission only show up as failed
 * sends.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.push.provider", havingValue = "firebase")
public class FirebasePushNotificationSender implements PushNotificationSender {
  private static final String APP_NAME = "mercado-backend";
  private static final int CONNECT_TIMEOUT_MILLIS = 5_000;
  private static final int READ_TIMEOUT_MILLIS = 10_000;

  private final FirebaseMessaging messaging;

  public FirebasePushNotificationSender(FirebaseProperties properties) {
    this.messaging = FirebaseMessaging.getInstance(firebaseApp(properties.credentials()));
    log.info("Firebase push notifications enabled");
  }

  @Override
  public PushSendResult send(String token, PushMessage message) {
    try {
      messaging.send(toFcmMessage(token, message));
      return PushSendResult.SENT;
    } catch (FirebaseMessagingException exception) {
      MessagingErrorCode code = exception.getMessagingErrorCode();
      if (code != MessagingErrorCode.UNREGISTERED) {
        // Only the error code is logged: neither the token nor the message content.
        log.warn("FCM send failed with code {}", code);
      }
      // INVALID_ARGUMENT can also mean a bad message, but ours has a fixed shape, so in practice
      // it is a malformed token.
      return switch (code) {
        case UNREGISTERED, SENDER_ID_MISMATCH, INVALID_ARGUMENT -> PushSendResult.INVALID_TOKEN;
        case UNAVAILABLE, INTERNAL, QUOTA_EXCEEDED -> PushSendResult.RETRY_LATER;
        case null, default -> PushSendResult.FAILED;
      };
    } catch (RuntimeException exception) {
      log.warn("FCM send failed unexpectedly: {}", exception.getClass().getSimpleName());
      return PushSendResult.FAILED;
    }
  }

  private static Message toFcmMessage(String token, PushMessage message) {
    Map<String, String> data = message.data() == null ? Map.of() : message.data();
    return Message.builder()
        .setToken(token)
        .setNotification(
            Notification.builder().setTitle(message.title()).setBody(message.body()).build())
        .putAllData(data)
        .setAndroidConfig(
            AndroidConfig.builder().setPriority(AndroidConfig.Priority.NORMAL).build())
        .build();
  }

  private static FirebaseApp firebaseApp(String configuredCredentials) {
    String json = credentialsJson(configuredCredentials);
    return FirebaseApp.getApps().stream()
        .filter(app -> app.getName().equals(APP_NAME))
        .findFirst()
        .orElseGet(() -> initialize(json));
  }

  private static FirebaseApp initialize(String json) {
    try {
      GoogleCredentials credentials =
          GoogleCredentials.fromStream(
              new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)));
      FirebaseOptions options =
          FirebaseOptions.builder()
              .setCredentials(credentials)
              .setConnectTimeout(CONNECT_TIMEOUT_MILLIS)
              .setReadTimeout(READ_TIMEOUT_MILLIS)
              .build();
      return FirebaseApp.initializeApp(options, APP_NAME);
    } catch (IOException exception) {
      // The cause is not repeated in the message: it could echo part of the credentials.
      throw new IllegalStateException(
          "FIREBASE_CREDENTIALS_JSON is not a valid Firebase service account key", exception);
    }
  }

  /** Accepts the service account JSON itself or its base64 encoding (a single line). */
  public static String credentialsJson(String configured) {
    if (configured == null || configured.isBlank()) {
      throw new IllegalStateException(
          "FIREBASE_CREDENTIALS_JSON is required when PUSH_PROVIDER=firebase");
    }
    String trimmed = configured.strip();
    if (trimmed.startsWith("{")) {
      return trimmed;
    }
    try {
      return new String(Base64.getDecoder().decode(trimmed), StandardCharsets.UTF_8);
    } catch (IllegalArgumentException notBase64) {
      throw new IllegalStateException(
          "FIREBASE_CREDENTIALS_JSON must be the service account JSON or its base64 on one line");
    }
  }
}
