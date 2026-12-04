package com.mercado.backend.flows;

import static org.assertj.core.api.Assertions.assertThat;

import com.mercado.backend.support.IntegrationTestSupport;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class PasswordRecoveryFlowTest extends IntegrationTestSupport {
  private static final String OLD_PASSWORD = "correct-horse-battery";
  private static final String NEW_PASSWORD = "a-brand-new-password";

  @Test
  void codeResetsThePasswordAndRevokesExistingSessions() {
    TestUser user = registerUser();
    ResponseEntity<Map> login = login(user.email(), OLD_PASSWORD);
    String refreshToken = (String) login.getBody().get("refreshToken");
    String pushToken = "fcm-token-" + System.nanoTime();
    post("/api/me/push-devices", Map.of("token", pushToken, "platform", "ANDROID"), user);

    assertThat(forgot(user.email()).getStatusCode()).isEqualTo(HttpStatus.OK);
    String code = mail.lastResetCodeFor(user.email());
    assertThat(code).matches("\\d{6}");

    // Verifying does not consume the code.
    assertThat(verify(user.email(), code).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
    assertThat(verify(user.email(), code).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

    assertThat(reset(user.email(), code, NEW_PASSWORD).getStatusCode())
        .isEqualTo(HttpStatus.NO_CONTENT);

    assertThat(login(user.email(), NEW_PASSWORD).getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(login(user.email(), OLD_PASSWORD).getStatusCode())
        .isEqualTo(HttpStatus.UNAUTHORIZED);
    assertThat(
            http.postForEntity(
                    url("/api/authentication/refresh"),
                    Map.of("refreshToken", refreshToken),
                    Map.class)
                .getStatusCode())
        .isEqualTo(HttpStatus.UNAUTHORIZED);
    // A lost phone stops getting notifications.
    assertThat(delete("/api/me/push-devices/" + pushToken, user).status())
        .isEqualTo(HttpStatus.NOT_FOUND);

    // The code works only once.
    assertInvalidCode(reset(user.email(), code, "yet-another-password"));
  }

  @Test
  void fiveWrongCodesInvalidateEvenTheRightOne() {
    TestUser user = registerUser();
    forgot(user.email());
    String code = mail.lastResetCodeFor(user.email());
    String wrong = "000000".equals(code) ? "111111" : "000000";

    for (int attempt = 1; attempt <= 5; attempt++) {
      assertInvalidCode(verify(user.email(), wrong));
    }

    assertInvalidCode(verify(user.email(), code));
    assertInvalidCode(reset(user.email(), code, NEW_PASSWORD));
    assertThat(login(user.email(), OLD_PASSWORD).getStatusCode()).isEqualTo(HttpStatus.OK);
  }

  @Test
  void unknownEmailsGetTheSameAnswers() {
    String email = "nobody-" + System.nanoTime() + "@example.test";

    assertThat(forgot(email).getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(mail.lastResetCodeFor(email)).isNull();
    assertInvalidCode(verify(email, "123456"));
    assertInvalidCode(reset(email, "123456", NEW_PASSWORD));
  }

  @Test
  void invalidRequestsAreRejected() {
    TestUser user = registerUser();
    forgot(user.email());
    String code = mail.lastResetCodeFor(user.email());

    ResponseEntity<Map> shortCode = verify(user.email(), "12345");
    assertThat(shortCode.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(shortCode.getBody()).containsEntry("code", "VALIDATION_FAILED");

    ResponseEntity<Map> shortPassword = reset(user.email(), code, "short");
    assertThat(shortPassword.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(shortPassword.getBody()).containsEntry("code", "VALIDATION_FAILED");

    ResponseEntity<Map> badEmail = forgot("not-an-email");
    assertThat(badEmail.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

    // Rejected requests did not use up the code.
    assertThat(reset(user.email(), code, NEW_PASSWORD).getStatusCode())
        .isEqualTo(HttpStatus.NO_CONTENT);
  }

  private static void assertInvalidCode(ResponseEntity<Map> response) {
    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(response.getBody()).containsEntry("code", "INVALID_RESET_CODE");
  }

  private ResponseEntity<Map> forgot(String email) {
    return http.postForEntity(
        url("/api/authentication/forgot-password"), Map.of("email", email), Map.class);
  }

  private ResponseEntity<Map> verify(String email, String code) {
    return http.postForEntity(
        url("/api/authentication/verify-reset-code"),
        Map.of("email", email, "code", code),
        Map.class);
  }

  private ResponseEntity<Map> reset(String email, String code, String newPassword) {
    return http.postForEntity(
        url("/api/authentication/reset-password"),
        Map.of("email", email, "code", code, "newPassword", newPassword),
        Map.class);
  }

  private ResponseEntity<Map> login(String email, String password) {
    return http.postForEntity(
        url("/api/authentication/login"), Map.of("email", email, "password", password), Map.class);
  }
}
