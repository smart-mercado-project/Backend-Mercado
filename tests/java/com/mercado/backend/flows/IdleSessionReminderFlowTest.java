package com.mercado.backend.flows;

import static org.assertj.core.api.Assertions.assertThat;

import com.mercado.backend.notification.application.port.PushMessage;
import com.mercado.backend.shopping.application.IdleSessionReminderService;
import com.mercado.backend.support.IntegrationTestSupport;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class IdleSessionReminderFlowTest extends IntegrationTestSupport {
  @Autowired IdleSessionReminderService reminders;

  private String registerDevice(TestUser user) {
    String token = "fcm-token-" + System.nanoTime();
    post("/api/me/push-devices", Map.of("token", token, "platform", "ANDROID"), user);
    return token;
  }

  private void addItem(TestUser user, String sessionId) {
    post("/api/shopping-sessions/" + sessionId, item("Tomate", "1", "KG", "5.00"), user);
  }

  @Test
  void anIdleActiveSessionIsRemindedExactlyOnce() {
    TestUser user = registerUser();
    String token = registerDevice(user);
    String sessionId = startSession(user, null);

    reminders.sendDueReminders();
    assertThat(push.sentTo(token)).isEmpty(); // not idle yet

    clock.advance(Duration.ofHours(4));
    reminders.sendDueReminders();
    reminders.sendDueReminders();

    assertThat(push.sentTo(token)).hasSize(1);
    PushMessage message = push.sentTo(token).get(0).message();
    assertThat(message.data().get("url")).contains(sessionId);
    assertThat(message.data()).containsEntry("type", "shopping_session_idle");
  }

  @Test
  void changingTheCartResetsTheIdleClock() {
    TestUser user = registerUser();
    String token = registerDevice(user);
    String sessionId = startSession(user, null);

    clock.advance(Duration.ofHours(2));
    addItem(user, sessionId);
    clock.advance(Duration.ofHours(2));
    reminders.sendDueReminders();
    assertThat(push.sentTo(token)).isEmpty(); // 2h since the last change

    clock.advance(Duration.ofHours(2));
    reminders.sendDueReminders();
    assertThat(push.sentTo(token)).hasSize(1);
  }

  @Test
  void completedAndCancelledSessionsAreNeverReminded() {
    TestUser completedUser = registerUser();
    String completedToken = registerDevice(completedUser);
    String completedSession = startSession(completedUser, null);
    addItem(completedUser, completedSession);
    post(
        "/api/shopping-sessions/" + completedSession + "/complete",
        null,
        completedUser); // TODO: adjust to the real route

    TestUser cancelledUser = registerUser();
    String cancelledToken = registerDevice(cancelledUser);
    String cancelledSession = startSession(cancelledUser, null);
    post(
        "/api/shopping-sessions/" + cancelledSession + "/cancel",
        null,
        cancelledUser); // adjust to the real route

    clock.advance(Duration.ofHours(4));
    reminders.sendDueReminders();

    assertThat(push.sentTo(completedToken)).isEmpty();
    assertThat(push.sentTo(cancelledToken)).isEmpty();
  }

  @Test
  void theReminderWaitsUntilTheUserHasADevice() {
    TestUser user = registerUser();
    startSession(user, null);
    clock.advance(Duration.ofHours(4));
    reminders.sendDueReminders(); // no device: the reminder must not be used up

    String token = registerDevice(user);
    reminders.sendDueReminders();

    assertThat(push.sentTo(token)).hasSize(1);
  }
}
