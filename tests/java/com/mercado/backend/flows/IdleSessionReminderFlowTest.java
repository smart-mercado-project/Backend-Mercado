package com.mercado.backend.flows;

import static org.assertj.core.api.Assertions.assertThat;

import com.mercado.backend.notification.application.port.PushMessage;
import com.mercado.backend.notification.application.port.PushSendResult;
import com.mercado.backend.shopping.application.IdleSessionReminderService;
import com.mercado.backend.support.IntegrationTestSupport;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

class IdleSessionReminderFlowTest extends IntegrationTestSupport {
  @Autowired IdleSessionReminderService reminders;

  private String registerDevice(TestUser user) {
    String token = "fcm-token-" + System.nanoTime();
    post("/api/me/push-devices", Map.of("token", token, "platform", "ANDROID"), user);
    return token;
  }

  private void addItem(TestUser user, String sessionId) {
    post(
        "/api/shopping-sessions/" + sessionId + "/cart-items",
        item("Tomate", "1", "KG", "5.00"),
        user);
  }

  @Test
  void anIdleActiveSessionIsRemindedExactlyOnce() {
    TestUser user = registerUser();
    String token = registerDevice(user);
    startSession(user, null);

    reminders.sendDueReminders();
    assertThat(push.sentTo(token)).isEmpty(); // not idle yet

    clock.advance(Duration.ofHours(4));
    reminders.sendDueReminders();
    reminders.sendDueReminders();

    assertThat(push.sentTo(token)).hasSize(1);
    PushMessage message = push.sentTo(token).get(0).message();
    assertThat(message.data()).containsEntry("url", "/basket");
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
    assertThat(
            post("/api/shopping-sessions/" + completedSession + "/complete", null, completedUser)
                .status())
        .isEqualTo(HttpStatus.CREATED);

    TestUser cancelledUser = registerUser();
    String cancelledToken = registerDevice(cancelledUser);
    String cancelledSession = startSession(cancelledUser, null);
    assertThat(
            post("/api/shopping-sessions/" + cancelledSession + "/cancel", null, cancelledUser)
                .status()
                .is2xxSuccessful())
        .isTrue();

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

  @Test
  void sessionsWithoutADeviceDoNotKeepOthersFromBeingReminded() {
    for (int i = 0; i < 101; i++) {
      startSession(registerUser(), null); // more than one batch, none with a device
    }
    TestUser user = registerUser();
    String token = registerDevice(user);
    startSession(user, null);
    clock.advance(Duration.ofHours(4));

    reminders.sendDueReminders();

    assertThat(push.sentTo(token)).hasSize(1);
  }

  @Test
  void aTemporaryFailureIsRetriedOnTheNextRun() {
    TestUser user = registerUser();
    String token = registerDevice(user);
    startSession(user, null);
    clock.advance(Duration.ofHours(4));

    push.failNextSend(token, PushSendResult.RETRY_LATER);
    reminders.sendDueReminders();
    assertThat(push.sentTo(token)).isEmpty();

    reminders.sendDueReminders();
    assertThat(push.sentTo(token)).hasSize(1);
  }

  @Test
  void aPermanentFailureUsesUpTheReminder() {
    TestUser user = registerUser();
    String token = registerDevice(user);
    startSession(user, null);
    clock.advance(Duration.ofHours(4));

    push.failNextSend(token, PushSendResult.FAILED);
    reminders.sendDueReminders();
    reminders.sendDueReminders();

    assertThat(push.sentTo(token)).isEmpty();
  }
}
