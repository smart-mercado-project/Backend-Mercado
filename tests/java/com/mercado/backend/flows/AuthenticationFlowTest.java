package com.mercado.backend.flows;

import static org.assertj.core.api.Assertions.assertThat;

import com.mercado.backend.support.IntegrationTestSupport;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;

class AuthenticationFlowTest extends IntegrationTestSupport {
  private static final String PASSWORD = "correct-horse-battery";
  private static final String TERMS_VERSION = "2026-11-07";

  @Autowired JwtEncoder jwtEncoder;
  @Autowired JdbcTemplate jdbc;

  @Test
  void confirmedUserKeepsTheLatestAcceptedTermsVersionAndTheConfirmationTime() {
    String email = "terms-test-" + System.nanoTime() + "@example.test";
    assertThat(startRegistration(email, "2026-01-01").getStatusCode())
        .isEqualTo(HttpStatus.ACCEPTED);
    // A repeated sign-up replaces the acceptance; any text is stored as received.
    pendingResendIntervalElapsed(email);
    assertThat(startRegistration(email, "legal-v2").getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);

    Instant beforeVerify = Instant.now();
    assertThat(verify(email, mail.lastCodeFor(email)).getStatusCode())
        .isEqualTo(HttpStatus.CREATED);

    Map<String, Object> user =
        jdbc.queryForMap(
            "SELECT accepted_terms_version, accepted_terms_at FROM users WHERE email = ?", email);
    assertThat(user.get("accepted_terms_version")).isEqualTo("legal-v2");
    assertThat(((Timestamp) user.get("accepted_terms_at")).toInstant())
        .isAfterOrEqualTo(beforeVerify.truncatedTo(ChronoUnit.MILLIS));
  }

  @Test
  void registrationWithoutTermsAcceptanceIsRejectedAndLeavesNothingPending() {
    String missing = "no-terms-" + System.nanoTime() + "@example.test";
    ResponseEntity<Map> withoutField =
        http.postForEntity(
            url("/api/authentication/register"),
            Map.of("fullName", "Api Test", "email", missing, "password", PASSWORD),
            Map.class);
    assertThat(withoutField.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(withoutField.getBody()).containsEntry("code", "VALIDATION_FAILED");
    assertThat((Map<String, Object>) withoutField.getBody().get("errors"))
        .containsKey("acceptedTermsVersion");

    String blank = "blank-terms-" + System.nanoTime() + "@example.test";
    assertThat(startRegistration(blank, "  ").getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    String tooLong = "long-terms-" + System.nanoTime() + "@example.test";
    assertThat(startRegistration(tooLong, "x".repeat(33)).getStatusCode())
        .isEqualTo(HttpStatus.BAD_REQUEST);

    for (String email : List.of(missing, blank, tooLong)) {
      assertThat(mail.lastCodeFor(email)).isNull();
      assertThat(
              jdbc.queryForObject(
                  "SELECT count(*) FROM pending_registrations WHERE email = ?",
                  Integer.class,
                  email))
          .isZero();
    }
  }

  private void pendingResendIntervalElapsed(String email) {
    jdbc.update(
        "UPDATE pending_registrations SET last_sent_at = last_sent_at - interval '1 minute'"
            + " WHERE email = ?",
        email);
  }

  @Test
  void registrationCreatesTheUserOnlyAfterEmailVerification() {
    String email = "api-test-" + System.nanoTime() + "@example.test";

    ResponseEntity<Map> started = startRegistration(email);
    assertThat(started.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
    String code = mail.lastCodeFor(email);
    assertThat(code).matches("\\d{6}");

    // The account does not exist until the code is confirmed.
    assertThat(login(email, PASSWORD).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

    ResponseEntity<Map> verified = verify(email, code);
    assertThat(verified.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    assertThat(verified.getBody()).doesNotContainKeys("tokenType", "expiresInSeconds");
    assertThat(verified.getBody()).containsKeys("accessToken", "refreshToken");

    // A code works only once.
    ResponseEntity<Map> replay = verify(email, code);
    assertThat(replay.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(replay.getBody()).containsEntry("code", "INVALID_VERIFICATION_CODE");

    ResponseEntity<Map> duplicate = startRegistration(email);
    assertThat(duplicate.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

    assertThat(login(email, "wrong-password").getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    assertThat(login(email, "🔥".repeat(19)).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    assertThat(login(email.toUpperCase(), PASSWORD).getStatusCode()).isEqualTo(HttpStatus.OK);
  }

  @Test
  void wrongCodesAreCountedAndTheRegistrationIsLockedAfterTooManyAttempts() {
    String email = "attempts-test-" + System.nanoTime() + "@example.test";
    startRegistration(email);
    String code = mail.lastCodeFor(email);
    String wrongCode = "000000".equals(code) ? "111111" : "000000";

    for (int attempt = 1; attempt <= 4; attempt++) {
      ResponseEntity<Map> wrong = verify(email, wrongCode);
      assertThat(wrong.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
      assertThat(wrong.getBody()).containsEntry("code", "INVALID_VERIFICATION_CODE");
    }

    ResponseEntity<Map> locked = verify(email, wrongCode);
    assertThat(locked.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(locked.getBody()).containsEntry("code", "TOO_MANY_VERIFICATION_ATTEMPTS");

    // The pending registration was deleted: even the right code no longer works.
    ResponseEntity<Map> afterLock = verify(email, code);
    assertThat(afterLock.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(afterLock.getBody()).containsEntry("code", "INVALID_VERIFICATION_CODE");
  }

  @Test
  void verifyWithoutPendingRegistrationAndInvalidCodeFormatAreRejected() {
    ResponseEntity<Map> unknown = verify("nobody-" + System.nanoTime() + "@example.test", "123456");
    assertThat(unknown.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(unknown.getBody()).containsEntry("code", "INVALID_VERIFICATION_CODE");

    ResponseEntity<Map> badFormat = verify("nobody@example.test", "abc");
    assertThat(badFormat.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(badFormat.getBody()).containsEntry("title", "Validation failed");
  }

  @Test
  void resendIsRateLimitedAndDoesNotRevealUnknownEmails() {
    String email = "resend-test-" + System.nanoTime() + "@example.test";
    startRegistration(email);

    ResponseEntity<Map> tooSoon = resend(email);
    assertThat(tooSoon.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
    assertThat(tooSoon.getBody()).containsEntry("code", "CODE_RESEND_TOO_SOON");

    ResponseEntity<Map> unknown = resend("nobody-" + System.nanoTime() + "@example.test");
    assertThat(unknown.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
  }

  @Test
  void refreshTokensRotateAndReplayRevokesTheSession() {
    String email = "refresh-test-" + System.nanoTime() + "@example.test";
    Map registration = registerAndVerify(email);
    String originalRefreshToken = (String) registration.get("refreshToken");

    ResponseEntity<Map> refreshed =
        http.postForEntity(
            url("/api/authentication/refresh"),
            Map.of("refreshToken", originalRefreshToken),
            Map.class);
    assertThat(refreshed.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(refreshed.getBody()).containsKeys("accessToken", "refreshToken");
    String rotatedRefreshToken = (String) refreshed.getBody().get("refreshToken");
    assertThat(rotatedRefreshToken).isNotEqualTo(originalRefreshToken);

    ResponseEntity<Map> replayed =
        http.postForEntity(
            url("/api/authentication/refresh"),
            Map.of("refreshToken", originalRefreshToken),
            Map.class);
    assertThat(replayed.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

    ResponseEntity<Map> revokedSession =
        http.postForEntity(
            url("/api/authentication/refresh"),
            Map.of("refreshToken", rotatedRefreshToken),
            Map.class);
    assertThat(revokedSession.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
  }

  @Test
  void protectedApiRejectsAnonymousAndInvalidRequestsHaveProblemDetails() {
    ResponseEntity<String> anonymous = http.getForEntity(url("/actuator/prometheus"), String.class);
    assertThat(anonymous.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

    HttpHeaders invalidTokenHeaders = new HttpHeaders();
    invalidTokenHeaders.setBearerAuth("not-a-valid-jwt");
    ResponseEntity<String> invalidToken =
        http.exchange(
            url("/actuator/prometheus"),
            HttpMethod.GET,
            new HttpEntity<>(invalidTokenHeaders),
            String.class);
    assertThat(invalidToken.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

    assertTokenRejected(
        token("https://wrong-issuer.example", "backend-api", Instant.now()), "wrong issuer");
    assertTokenRejected(
        token("http://localhost:8080", "wrong-audience", Instant.now()), "wrong audience");
    assertTokenRejected(
        token("http://localhost:8080", "backend-api", Instant.now().minusSeconds(600)),
        "expired timestamp");

    String invalidSignature = token("http://localhost:8080", "backend-api", Instant.now());
    int signatureStart = invalidSignature.lastIndexOf('.') + 1;
    // Change a significant Base64URL character; trailing characters can contain unused padding
    // bits.
    char replacement = invalidSignature.charAt(signatureStart) == 'a' ? 'b' : 'a';
    invalidSignature =
        invalidSignature.substring(0, signatureStart)
            + replacement
            + invalidSignature.substring(signatureStart + 1);
    assertTokenRejected(invalidSignature, "invalid signature");

    ResponseEntity<Map> invalid =
        http.postForEntity(
            url("/api/authentication/register"),
            Map.of("email", "not-an-email", "password", "short"),
            Map.class);
    assertThat(invalid.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(invalid.getBody()).containsEntry("title", "Validation failed");
    assertThat(invalid.getBody()).containsKey("errors");

    ResponseEntity<Map> oversizedPassword =
        http.postForEntity(
            url("/api/authentication/register"),
            Map.of(
                "fullName",
                "Unicode Tester",
                "email",
                "unicode-password@example.test",
                "password",
                "🔥".repeat(19),
                "acceptedTermsVersion",
                TERMS_VERSION),
            Map.class);
    assertThat(oversizedPassword.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(oversizedPassword.getBody()).containsEntry("code", "PASSWORD_TOO_LONG");

    ResponseEntity<String> scalar = http.getForEntity(url("/docs"), String.class);
    assertThat(scalar.getStatusCode()).isEqualTo(HttpStatus.OK);

    ResponseEntity<String> openApi = http.getForEntity(url("/api"), String.class);
    assertThat(openApi.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(openApi.getBody()).contains("/api/authentication/register");
  }

  private ResponseEntity<Map> startRegistration(String email) {
    return startRegistration(email, TERMS_VERSION);
  }

  private ResponseEntity<Map> startRegistration(String email, String termsVersion) {
    return http.postForEntity(
        url("/api/authentication/register"),
        Map.of(
            "fullName",
            "Api Test",
            "email",
            email,
            "password",
            PASSWORD,
            "acceptedTermsVersion",
            termsVersion),
        Map.class);
  }

  private ResponseEntity<Map> verify(String email, String code) {
    return http.postForEntity(
        url("/api/authentication/register/verify"),
        Map.of("email", email, "code", code),
        Map.class);
  }

  private ResponseEntity<Map> resend(String email) {
    return http.postForEntity(
        url("/api/authentication/register/resend"), Map.of("email", email), Map.class);
  }

  private ResponseEntity<Map> login(String email, String password) {
    return http.postForEntity(
        url("/api/authentication/login"), Map.of("email", email, "password", password), Map.class);
  }

  private Map registerAndVerify(String email) {
    assertThat(startRegistration(email).getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
    ResponseEntity<Map> verified = verify(email, mail.lastCodeFor(email));
    assertThat(verified.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    return verified.getBody();
  }

  private String token(String issuer, String audience, Instant issuedAt) {
    JwtClaimsSet claims =
        JwtClaimsSet.builder()
            .issuer(issuer)
            .subject(UUID.randomUUID().toString())
            .audience(List.of(audience))
            .issuedAt(issuedAt)
            .expiresAt(issuedAt.plusSeconds(300))
            .claim("scope", "USER")
            .build();
    return jwtEncoder
        .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
        .getTokenValue();
  }

  private void assertTokenRejected(String token, String reason) {
    HttpHeaders headers = new HttpHeaders();
    headers.setBearerAuth(token);
    ResponseEntity<String> response =
        http.exchange(
            url("/actuator/prometheus"), HttpMethod.GET, new HttpEntity<>(headers), String.class);
    assertThat(response.getStatusCode())
        .as("token with %s should be rejected", reason)
        .isEqualTo(HttpStatus.UNAUTHORIZED);
  }
}
