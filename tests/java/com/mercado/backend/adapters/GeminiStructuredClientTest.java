package com.mercado.backend.adapters;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.mercado.backend.capture.application.LabelImage;
import com.mercado.backend.capture.application.port.InterpreterUnavailableException;
import com.mercado.backend.capture.application.port.InterpreterUnavailableException.Reason;
import com.mercado.backend.integration.gemini.GeminiProperties;
import com.mercado.backend.integration.gemini.GeminiStructuredClient;
import com.mercado.backend.integration.llm.LlmProperties;
import com.mercado.backend.integration.llm.StructuredRequest;
import com.mercado.backend.integration.llm.StructuredResult;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The Gemini client over real HTTP against a local server serving Gemini-shaped responses. */
class GeminiStructuredClientTest {
  private static final JsonMapper JSON = JsonMapper.builder().build();

  private HttpServer server;
  private final AtomicReference<Answer> answer = new AtomicReference<>();
  private final AtomicReference<String> path = new AtomicReference<>();
  private final AtomicReference<String> key = new AtomicReference<>();
  private final AtomicReference<JsonNode> body = new AtomicReference<>();
  private final List<String> warmUps = new CopyOnWriteArrayList<>();

  private record Answer(int status, String fixture, Map<String, String> headers, long delayMs) {
    static Answer of(int status, String fixture) {
      return new Answer(status, fixture, Map.of(), 0);
    }
  }

  @BeforeEach
  void startServer() throws IOException {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext("/", this::serve);
    server.start();
  }

  @AfterEach
  void stopServer() {
    server.stop(0);
  }

  @Test
  void sendsAStructuredRequestAndReadsTheAnswerWithoutThoughts() {
    answer.set(Answer.of(200, "success.json"));

    StructuredResult result =
        client(Duration.ofSeconds(2))
            .generate(request(new LabelImage("image/jpeg", new byte[] {1, 2, 3})));

    assertThat(path.get()).isEqualTo("/v1beta/models/gemini-3.5-flash-lite:generateContent");
    assertThat(key.get()).isEqualTo("test-key");
    JsonNode sent = body.get();
    assertThat(sent.path("systemInstruction").path("parts").path(0).path("text").asString())
        .isEqualTo("instruction");
    JsonNode parts = sent.path("contents").path(0).path("parts");
    assertThat(parts.path(0).path("text").asString()).isEqualTo("kind: SHELF_LABEL");
    assertThat(parts.path(1).path("inlineData").path("mimeType").asString())
        .isEqualTo("image/jpeg");
    assertThat(parts.path(1).path("inlineData").path("data").asString()).isEqualTo("AQID");
    JsonNode generation = sent.path("generationConfig");
    assertThat(generation.path("responseMimeType").asString()).isEqualTo("application/json");
    assertThat(generation.path("responseJsonSchema").path("type").asString()).isEqualTo("object");
    assertThat(generation.path("maxOutputTokens").intValue()).isEqualTo(512);
    assertThat(generation.path("thinkingConfig").path("thinkingLevel").asString())
        .isEqualTo("minimal");
    assertThat(generation.path("mediaResolution").asString()).isEqualTo("MEDIA_RESOLUTION_LOW");

    assertThat(result.json())
        .startsWith("{\"notALabel\":false")
        .doesNotContain("Reading the label");
    assertThat(result.usage().inputTokens()).isEqualTo(958);
    assertThat(result.usage().outputTokens()).isEqualTo(71);
    assertThat(result.usage().thinkingTokens()).isEqualTo(12);
  }

  @Test
  void keepsTheConnectionWarmOnlyAfterAReading() {
    answer.set(Answer.of(200, "success.json"));
    GeminiStructuredClient client = client(Duration.ofSeconds(2));

    client.keepConnectionWarm();
    assertThat(warmUps).isEmpty();

    client.generate(request(null));
    client.keepConnectionWarm();

    assertThat(warmUps).containsExactly("/v1beta/models/gemini-3.5-flash-lite");
  }

  @Test
  void textOnlyRequestsCarryNoImageSettings() {
    answer.set(Answer.of(200, "success.json"));

    client(Duration.ofSeconds(2)).generate(request(null));

    assertThat(body.get().path("contents").path(0).path("parts").size()).isEqualTo(1);
    assertThat(body.get().path("generationConfig").has("mediaResolution")).isFalse();
  }

  @Test
  void aTruncatedOrBlockedAnswerIsUnusable() {
    answer.set(Answer.of(200, "max-tokens.json"));
    assertFails(Reason.INVALID_OUTPUT);

    answer.set(Answer.of(200, "blocked.json"));
    assertFails(Reason.BLOCKED);
  }

  @Test
  void aRateLimitCarriesTheDelayToHonor() {
    answer.set(new Answer(429, "rate-limited.json", Map.of("Retry-After", "42"), 0));
    assertThat(failure().retryAfter()).isEqualTo(Duration.ofSeconds(42));

    answer.set(Answer.of(429, "rate-limited.json"));
    InterpreterUnavailableException fromBody = failure();
    assertThat(fromBody.reason()).isEqualTo(Reason.RATE_LIMITED);
    assertThat(fromBody.retryAfter()).isEqualTo(Duration.ofSeconds(17));
  }

  @Test
  void otherHttpErrorsAndTimeoutsAreUnavailable() {
    answer.set(Answer.of(403, "forbidden.json"));
    assertFails(Reason.HTTP_ERROR);

    answer.set(Answer.of(500, "forbidden.json"));
    assertFails(Reason.HTTP_ERROR);

    answer.set(new Answer(200, "success.json", Map.of(), 1_500));
    assertThatThrownBy(() -> client(Duration.ofMillis(300)).generate(request(null)))
        .isInstanceOfSatisfying(
            InterpreterUnavailableException.class,
            failure -> assertThat(failure.reason()).isEqualTo(Reason.TIMEOUT));
  }

  @Test
  void refusesToStartWithoutAKey() {
    assertThatThrownBy(
            () ->
                new GeminiStructuredClient(
                    new GeminiProperties("", null, null, null, null),
                    new LlmProperties("gemini", null, null),
                    JSON))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("GEMINI_API_KEY");
  }

  private void assertFails(Reason reason) {
    assertThat(failure().reason()).isEqualTo(reason);
  }

  private InterpreterUnavailableException failure() {
    try {
      client(Duration.ofSeconds(2)).generate(request(null));
    } catch (InterpreterUnavailableException failure) {
      return failure;
    }
    throw new AssertionError("expected the client to fail");
  }

  private GeminiStructuredClient client(Duration timeout) {
    return new GeminiStructuredClient(
        new GeminiProperties(
            "test-key", null, "http://127.0.0.1:" + server.getAddress().getPort(), null, null),
        new LlmProperties("gemini", timeout, null),
        JSON);
  }

  private static StructuredRequest request(LabelImage image) {
    return new StructuredRequest(
        "instruction",
        "kind: SHELF_LABEL",
        image,
        JSON.readTree("{\"type\":\"object\"}"),
        512,
        Duration.ofSeconds(2));
  }

  private void serve(HttpExchange exchange) throws IOException {
    if ("GET".equals(exchange.getRequestMethod())) {
      warmUps.add(exchange.getRequestURI().getPath());
      byte[] model = "{\"name\":\"models/gemini-3.5-flash-lite\"}".getBytes(StandardCharsets.UTF_8);
      exchange.sendResponseHeaders(200, model.length);
      exchange.getResponseBody().write(model);
      exchange.close();
      return;
    }
    path.set(exchange.getRequestURI().getPath());
    key.set(exchange.getRequestHeaders().getFirst("x-goog-api-key"));
    body.set(
        JSON.readTree(
            new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
    Answer current = answer.get();
    if (current.delayMs() > 0) {
      try {
        Thread.sleep(current.delayMs());
      } catch (InterruptedException interrupted) {
        Thread.currentThread().interrupt();
      }
    }
    byte[] response;
    try (InputStream fixture =
        getClass().getClassLoader().getResourceAsStream("gemini/" + current.fixture())) {
      response = fixture.readAllBytes();
    }
    current.headers().forEach((name, value) -> exchange.getResponseHeaders().add(name, value));
    exchange.getResponseHeaders().add("Content-Type", "application/json");
    try {
      exchange.sendResponseHeaders(current.status(), response.length);
      exchange.getResponseBody().write(response);
    } catch (IOException clientGone) {
      // the client timed out and closed the connection
    } finally {
      exchange.close();
    }
  }
}
