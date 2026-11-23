package com.mercado.backend.flows;

import static org.assertj.core.api.Assertions.assertThat;

import com.mercado.backend.notification.application.PushNotificationService;
import com.mercado.backend.notification.application.port.PushMessage;
import com.mercado.backend.notification.application.port.PushSendResult;
import com.mercado.backend.support.IntegrationTestSupport;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.JwtDecoder;

class PushDeviceFlowTest extends IntegrationTestSupport {
  private static final String DEVICES = "/api/me/push-devices";

  private static Map<String, Object> device(String token) {
    return Map.of("token", token, "platform", "ANDROID");
  }

  private static String newToken() {
    return "fcm-token-" + System.nanoTime();
  }

  @Test
  void registeringTheSameTokenTwiceKeepsASingleDevice() {
    TestUser user = registerUser();
    String token = newToken();

    assertThat(post(DEVICES, device(token), user).status()).isEqualTo(HttpStatus.NO_CONTENT);
    assertThat(post(DEVICES, device(token), user).status()).isEqualTo(HttpStatus.NO_CONTENT);

    assertThat(delete(DEVICES + "/" + token, user).status()).isEqualTo(HttpStatus.NO_CONTENT);
    assertThat(delete(DEVICES + "/" + token, user).status()).isEqualTo(HttpStatus.NOT_FOUND);
  }

  @Test
  void aTokenRegisteredByAnotherAccountMovesToTheNewOwner() {
    TestUser first = registerUser();
    TestUser second = registerUser();
    String token = newToken();

    post(DEVICES, device(token), first);
    post(DEVICES, device(token), second);

    assertThat(delete(DEVICES + "/" + token, first).status()).isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(delete(DEVICES + "/" + token, second).status()).isEqualTo(HttpStatus.NO_CONTENT);
  }

  @Test
  void usersCannotRemoveAnotherUsersToken() {
    TestUser owner = registerUser();
    TestUser other = registerUser();
    String token = newToken();
    post(DEVICES, device(token), owner);

    Json attempt = delete(DEVICES + "/" + token, other);
    assertThat(attempt.status()).isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(attempt.code()).isEqualTo("PUSH_DEVICE_NOT_FOUND");

    // the owner's registration is untouched
    assertThat(delete(DEVICES + "/" + token, owner).status()).isEqualTo(HttpStatus.NO_CONTENT);
  }

  @Test
  void invalidRegistrationsAreRejected() {
    TestUser user = registerUser();

    Json blank = post(DEVICES, Map.of("token", " ", "platform", "ANDROID"), user);
    assertThat(blank.status()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(blank.code()).isEqualTo("VALIDATION_FAILED");

    Json noPlatform = post(DEVICES, Map.of("token", newToken()), user);
    assertThat(noPlatform.status()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(noPlatform.code()).isEqualTo("VALIDATION_FAILED");

    Json tooLong = post(DEVICES, device("x".repeat(513)), user);
    assertThat(tooLong.status()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(tooLong.code()).isEqualTo("VALIDATION_FAILED");

    Json unsupported = post(DEVICES, Map.of("token", newToken(), "platform", "IOS"), user);
    assertThat(unsupported.status()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(unsupported.code()).isEqualTo("MALFORMED_REQUEST");
  }

  @Test
  void anonymousRequestsAreRejected() {
    assertThat(post(DEVICES, device(newToken()), null).status()).isEqualTo(HttpStatus.UNAUTHORIZED);
    assertThat(delete(DEVICES + "/" + newToken(), null).status())
        .isEqualTo(HttpStatus.UNAUTHORIZED);
  }

  @Test
  void logoutAllRemovesTheUsersTokens() {
    TestUser user = registerUser();
    String token = newToken();
    post(DEVICES, device(token), user);

    assertThat(post("/api/authentication/logout-all", null, user).status().is2xxSuccessful())
        .isTrue();

    assertThat(delete(DEVICES + "/" + token, user).status()).isEqualTo(HttpStatus.NOT_FOUND);
  }

  @Autowired PushNotificationService notifications;
  @Autowired JwtDecoder jwtDecoder;

  @Test
  void tokensReportedAsUnregisteredAreDeleted() {
    TestUser user = registerUser();
    UUID userId = UUID.fromString(jwtDecoder.decode(user.accessToken()).getSubject());
    String live = newToken();
    String dead = newToken();
    post(DEVICES, device(live), user);
    post(DEVICES, device(dead), user);
    push.failNextSend(dead, PushSendResult.INVALID_TOKEN);

    int delivered =
        notifications
            .notifyUser(userId, new PushMessage("Title", "Body", Map.of("url", "x")))
            .delivered();

    assertThat(delivered).isEqualTo(1);
    assertThat(push.sentTo(live)).hasSize(1);
    assertThat(delete(DEVICES + "/" + dead, user).status()).isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(delete(DEVICES + "/" + live, user).status()).isEqualTo(HttpStatus.NO_CONTENT);
  }
}
