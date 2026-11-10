package com.mercado.backend.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Base class for HTTP integration tests. All subclasses share one PostgreSQL container and, when
 * their configuration is identical, one Spring application context.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "app.security.jwt.secret=VGhpcy10ZXN0LW9ubHktc2VjcmV0LWtleS0zMi1ieXRlcw==",
      "app.security.jwt.issuer=http://localhost:8080",
      "app.security.jwt.audience=backend-api",
      "app.security.jwt.access-token-ttl=900"
    })
@Import({TestMailConfig.class, TestPushConfig.class, TestClockConfig.class})
@AutoConfigureTestRestTemplate
public abstract class IntegrationTestSupport {
  @ServiceConnection
  protected static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18");

  @Autowired protected CapturingMailProvider mail;
  @Autowired protected FakePushNotificationSender push;
  @Autowired protected AdjustableClock clock;

  static {
    postgres.start();
  }

  @LocalServerPort protected int port;

  @Autowired protected TestRestTemplate http;

  protected String url(String path) {
    return "http://localhost:" + port + path;
  }

  /** Registers and verifies a new user with a unique email and returns it. */
  protected TestUser registerUser() {
    String email = "user-" + System.nanoTime() + "@example.test"; // already lowercase
    String password = "correct-horse-battery";

    ResponseEntity<Map> started =
        http.postForEntity(
            url("/api/authentication/register"),
            Map.of(
                "fullName",
                "Test User",
                "email",
                email,
                "password",
                password,
                "acceptedTermsVersion",
                "2026-11-07"),
            Map.class);
    assertThat(started.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);

    ResponseEntity<Map> verified =
        http.postForEntity(
            url("/api/authentication/register/verify"),
            Map.of("email", email, "code", mail.lastCodeFor(email)),
            Map.class);
    assertThat(verified.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    return new TestUser(email, (String) verified.getBody().get("accessToken"));
  }

  /** Sends an authenticated JSON request; {@code user} may be null for anonymous calls. */
  protected <T> ResponseEntity<T> request(
      HttpMethod method, String path, Object body, TestUser user, Class<T> responseType) {
    HttpHeaders headers = new HttpHeaders();
    if (user != null) {
      headers.setBearerAuth(user.accessToken());
    }
    return http.exchange(url(path), method, new HttpEntity<>(body, headers), responseType);
  }

  protected Json get(String path, TestUser user) {
    return Json.of(request(HttpMethod.GET, path, null, user, Map.class));
  }

  protected Json post(String path, Object body, TestUser user) {
    return Json.of(request(HttpMethod.POST, path, body, user, Map.class));
  }

  protected Json patch(String path, Object body, TestUser user) {
    return Json.of(request(HttpMethod.PATCH, path, body, user, Map.class));
  }

  protected Json put(String path, Object body, TestUser user) {
    return Json.of(request(HttpMethod.PUT, path, body, user, Map.class));
  }

  /** Sends a raw JSON body, for cases such as explicit nulls that a Map would lose. */
  protected Json patchJson(String path, String json, TestUser user) {
    HttpHeaders headers = new HttpHeaders();
    headers.setContentType(MediaType.APPLICATION_JSON);
    headers.setBearerAuth(user.accessToken());
    return Json.of(
        http.exchange(url(path), HttpMethod.PATCH, new HttpEntity<>(json, headers), Map.class));
  }

  protected Json delete(String path, TestUser user) {
    return Json.of(request(HttpMethod.DELETE, path, null, user, Map.class));
  }

  /** Starts a session with an optional budget and returns its id. */
  protected String startSession(TestUser user, String budget) {
    Map<String, Object> body = new HashMap<>();
    if (budget != null) {
      body.put("budgetAmount", budget);
    }
    Json started = post("/api/shopping-sessions", body, user);
    assertThat(started.status()).isEqualTo(HttpStatus.CREATED);
    return started.string("id");
  }

  protected static Map<String, Object> item(
      String name, String quantity, String unit, String price) {
    Map<String, Object> body = new HashMap<>();
    body.put("name", name);
    body.put("quantity", quantity);
    body.put("unit", unit);
    body.put("priceAmount", price);
    return body;
  }

  protected static Map<String, Object> packaged(
      String name,
      String brand,
      String content,
      String contentUnit,
      String packages,
      String price) {
    Map<String, Object> body = item(name, packages, "PACKAGE", price);
    body.put("brand", brand);
    body.put("packageContent", Map.of("quantity", content, "unit", contentUnit));
    return body;
  }

  protected record TestUser(String email, String accessToken) {}

  /** A response with a JSON object body and small navigation helpers. */
  public record Json(HttpStatus status, Map<String, Object> body) {
    static Json of(ResponseEntity<Map> response) {
      return new Json(HttpStatus.valueOf(response.getStatusCode().value()), response.getBody());
    }

    public Object at(String path) {
      Object current = body;
      for (String part : path.split("\\.")) {
        if (current instanceof Map<?, ?> map) {
          current = map.get(part);
        } else if (current instanceof List<?> list) {
          current = list.get(Integer.parseInt(part));
        } else {
          return null;
        }
      }
      return current;
    }

    public String string(String path) {
      Object value = at(path);
      return value == null ? null : value.toString();
    }

    @SuppressWarnings("unchecked")
    public List<Object> list(String path) {
      return (List<Object>) at(path);
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> map(String path) {
      return (Map<String, Object>) at(path);
    }

    public String code() {
      return string("code");
    }
  }
}
