package com.example.backend;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "app.security.jwt.secret=VGhpcy10ZXN0LW9ubHktc2VjcmV0LWtleS0zMi1ieXRlcw==",
      "app.security.jwt.issuer=http://localhost:8080",
      "app.security.jwt.audience=backend-api",
      "app.security.jwt.access-token-ttl=900"
    })
@AutoConfigureTestRestTemplate
class ApiIntegrationTest {
  @Container @ServiceConnection
  static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18");

  @LocalServerPort int port;

  @Autowired TestRestTemplate http;

  @Autowired JwtEncoder jwtEncoder;

  @Test
  void registerLoginAndTaskLifecycleWorkAgainstPostgresql() {
    String email = "api-test-" + System.nanoTime() + "@example.test";
    ResponseEntity<Map> registration =
        http.postForEntity(
            url("/api/authentication/register"),
            Map.of("email", email, "password", "correct-horse-battery"),
            Map.class);

    assertThat(registration.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    assertThat(registration.getBody()).doesNotContainKeys("tokenType", "expiresInSeconds");
    assertThat(registration.getBody()).containsKeys("accessToken", "refreshToken");
    String token = (String) registration.getBody().get("accessToken");

    ResponseEntity<Map> duplicate =
        http.postForEntity(
            url("/api/authentication/register"),
            Map.of("email", email, "password", "correct-horse-battery"),
            Map.class);
    assertThat(duplicate.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

    ResponseEntity<Map> invalidLogin =
        http.postForEntity(
            url("/api/authentication/login"),
            Map.of("email", email, "password", "wrong-password"),
            Map.class);
    assertThat(invalidLogin.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

    ResponseEntity<Map> oversizedLogin =
        http.postForEntity(
            url("/api/authentication/login"),
            Map.of("email", email, "password", "🔥".repeat(19)),
            Map.class);
    assertThat(oversizedLogin.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

    HttpHeaders headers = new HttpHeaders();
    headers.setBearerAuth(token);
    headers.setContentType(MediaType.APPLICATION_JSON);

    ResponseEntity<Map> created =
        http.postForEntity(
            url("/api/tasks"),
            new HttpEntity<>(Map.of("title", "Integration task"), headers),
            Map.class);
    assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    String taskId = (String) created.getBody().get("id");

    ResponseEntity<String> list =
        http.exchange(url("/api/tasks"), HttpMethod.GET, new HttpEntity<>(headers), String.class);
    assertThat(list.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(list.getBody()).contains("Integration task");

    ResponseEntity<Map> anotherAccount =
        http.postForEntity(
            url("/api/authentication/register"),
            Map.of(
                "email",
                "other-" + System.nanoTime() + "@example.test",
                "password",
                "correct-horse-battery"),
            Map.class);
    assertThat(anotherAccount.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    HttpHeaders otherHeaders = new HttpHeaders();
    otherHeaders.setBearerAuth((String) anotherAccount.getBody().get("accessToken"));

    ResponseEntity<String> otherTasks =
        http.exchange(
            url("/api/tasks"), HttpMethod.GET, new HttpEntity<>(otherHeaders), String.class);
    assertThat(otherTasks.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(otherTasks.getBody()).doesNotContain("Integration task");

    ResponseEntity<String> otherUpdate =
        http.exchange(
            url("/api/tasks/" + taskId),
            HttpMethod.PATCH,
            new HttpEntity<>(Map.of("title", "Hijacked task"), otherHeaders),
            String.class);
    assertThat(otherUpdate.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

    ResponseEntity<Void> otherDelete =
        http.exchange(
            url("/api/tasks/" + taskId),
            HttpMethod.DELETE,
            new HttpEntity<>(otherHeaders),
            Void.class);
    assertThat(otherDelete.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

    ResponseEntity<Map> emptyUpdate =
        http.exchange(
            url("/api/tasks/" + taskId),
            HttpMethod.PATCH,
            new HttpEntity<>(Map.of(), headers),
            Map.class);
    assertThat(emptyUpdate.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

    ResponseEntity<Map> whitespaceTitle =
        http.exchange(
            url("/api/tasks/" + taskId),
            HttpMethod.PATCH,
            new HttpEntity<>(Map.of("title", "   "), headers),
            Map.class);
    assertThat(whitespaceTitle.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

    ResponseEntity<String> ownerStillHasTask =
        http.exchange(url("/api/tasks"), HttpMethod.GET, new HttpEntity<>(headers), String.class);
    assertThat(ownerStillHasTask.getBody()).contains("Integration task");
    assertThat(ownerStillHasTask.getBody()).doesNotContain("Hijacked task");

    ResponseEntity<Map> updated =
        http.exchange(
            url("/api/tasks/" + taskId),
            HttpMethod.PATCH,
            new HttpEntity<>(Map.of("completed", true), headers),
            Map.class);
    assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(updated.getBody()).containsEntry("completed", true);

    ResponseEntity<Void> deleted =
        http.exchange(
            url("/api/tasks/" + taskId), HttpMethod.DELETE, new HttpEntity<>(headers), Void.class);
    assertThat(deleted.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

    ResponseEntity<Map> login =
        http.postForEntity(
            url("/api/authentication/login"),
            Map.of("email", email.toUpperCase(), "password", "correct-horse-battery"),
            Map.class);
    assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(login.getBody()).doesNotContainKeys("tokenType", "expiresInSeconds");
  }

  @Test
  void refreshTokensRotateAndReplayRevokesTheSession() {
    String email = "refresh-test-" + System.nanoTime() + "@example.test";
    ResponseEntity<Map> registration =
        http.postForEntity(
            url("/api/authentication/register"),
            Map.of("email", email, "password", "correct-horse-battery"),
            Map.class);
    assertThat(registration.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    String originalRefreshToken = (String) registration.getBody().get("refreshToken");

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
    ResponseEntity<String> anonymous = http.getForEntity(url("/api/tasks"), String.class);
    assertThat(anonymous.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

    HttpHeaders invalidTokenHeaders = new HttpHeaders();
    invalidTokenHeaders.setBearerAuth("not-a-valid-jwt");
    ResponseEntity<String> invalidToken =
        http.exchange(
            url("/api/tasks"), HttpMethod.GET, new HttpEntity<>(invalidTokenHeaders), String.class);
    assertThat(invalidToken.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

    assertTokenRejected(token("https://wrong-issuer.example", "backend-api", Instant.now()));
    assertTokenRejected(token("http://localhost:8080", "wrong-audience", Instant.now()));
    assertTokenRejected(
        token("http://localhost:8080", "backend-api", Instant.now().minusSeconds(600)));

    String invalidSignature = token("http://localhost:8080", "backend-api", Instant.now());
    char replacement = invalidSignature.charAt(invalidSignature.length() - 1) == 'a' ? 'b' : 'a';
    invalidSignature = invalidSignature.substring(0, invalidSignature.length() - 1) + replacement;
    assertTokenRejected(invalidSignature);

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
            Map.of("email", "unicode-password@example.test", "password", "🔥".repeat(19)),
            Map.class);
    assertThat(oversizedPassword.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(oversizedPassword.getBody()).containsEntry("code", "PASSWORD_TOO_LONG");

    ResponseEntity<String> scalar = http.getForEntity(url("/docs"), String.class);
    assertThat(scalar.getStatusCode()).isEqualTo(HttpStatus.OK);

    ResponseEntity<String> openApi = http.getForEntity(url("/api"), String.class);
    assertThat(openApi.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(openApi.getBody()).contains("/api/tasks");
  }

  private String url(String path) {
    return "http://localhost:" + port + path;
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

  private void assertTokenRejected(String token) {
    HttpHeaders headers = new HttpHeaders();
    headers.setBearerAuth(token);
    ResponseEntity<String> response =
        http.exchange(url("/api/tasks"), HttpMethod.GET, new HttpEntity<>(headers), String.class);
    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
  }
}
