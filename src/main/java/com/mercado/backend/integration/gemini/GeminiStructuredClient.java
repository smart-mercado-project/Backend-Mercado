package com.mercado.backend.integration.gemini;

import com.mercado.backend.capture.application.port.InterpreterUnavailableException;
import com.mercado.backend.capture.application.port.InterpreterUnavailableException.Reason;
import com.mercado.backend.integration.llm.LlmProperties;
import com.mercado.backend.integration.llm.LlmUsage;
import com.mercado.backend.integration.llm.StructuredGenerationClient;
import com.mercado.backend.integration.llm.StructuredRequest;
import com.mercado.backend.integration.llm.StructuredResult;
import java.io.InterruptedIOException;
import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Structured generation with the Gemini API ({@code generateContent}) on the paid tier, where
 * prompts are not used to improve Google products. The key travels in a header, never in the URL.
 * There is no retry: the shopper is waiting, and the rules answer at once.
 */
@Slf4j
@Component
@ConditionalOnExpression(
    "'${app.capture.interpreter:rules}' == 'llm' and '${app.capture.llm.provider:gemini}' == 'gemini'")
public class GeminiStructuredClient implements StructuredGenerationClient {
  private static final Set<String> BLOCKED =
      Set.of("SAFETY", "RECITATION", "BLOCKLIST", "PROHIBITED_CONTENT", "SPII", "IMAGE_SAFETY");
  private static final Pattern DELAY = Pattern.compile("^(\\d+(?:\\.\\d+)?)s$");
  private static final Duration KEEP_WARM_FOR = Duration.ofMinutes(5);

  private final GeminiProperties properties;
  private final RestClient http;
  private final JsonMapper json;
  private volatile Long lastUsedAt;

  public GeminiStructuredClient(GeminiProperties properties, LlmProperties llm, JsonMapper json) {
    if (properties.apiKey() == null || properties.apiKey().isBlank()) {
      throw new IllegalStateException(
          "GEMINI_API_KEY is required when CAPTURE_INTERPRETER=llm and CAPTURE_LLM_PROVIDER=gemini");
    }
    HttpClient httpClient = HttpClient.newBuilder().connectTimeout(llm.timeout()).build();
    JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
    requestFactory.setReadTimeout(llm.timeout());
    this.properties = properties;
    this.http =
        RestClient.builder()
            .requestFactory(requestFactory)
            .baseUrl(properties.baseUrl())
            .defaultHeader("x-goog-api-key", properties.apiKey())
            .build();
    this.json = json;
  }

  @Override
  public String modelId() {
    return "gemini/" + properties.model();
  }

  /**
   * Keeps the connection to Gemini open while labels are being read. The JDK client closes a
   * connection after 30 s idle, and opening a new one costs a TCP and TLS handshake on the
   * shopper's next reading. For a while after each reading, a model description (no generation, no
   * tokens) is fetched often enough to keep the connection alive; afterwards nothing is sent.
   */
  @Scheduled(fixedDelayString = "PT25S", initialDelayString = "PT25S")
  public void keepConnectionWarm() {
    Long last = lastUsedAt;
    if (last == null || System.nanoTime() - last > KEEP_WARM_FOR.toNanos()) {
      return;
    }
    try {
      http.get().uri("/v1beta/models/{model}", properties.model()).retrieve().toBodilessEntity();
    } catch (RestClientException unreachable) {
      // Nothing to keep warm; the next reading opens a connection as usual.
      log.debug("Gemini warm-up failed: {}", unreachable.toString());
    }
  }

  @Override
  public StructuredResult generate(StructuredRequest request) {
    lastUsedAt = System.nanoTime();
    String body = json.writeValueAsString(body(request));
    String answer;
    try {
      answer =
          http.post()
              .uri("/v1beta/models/{model}:generateContent", properties.model())
              .contentType(MediaType.APPLICATION_JSON)
              .body(body)
              .exchange(
                  (sent, response) -> {
                    String text =
                        new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8);
                    int status = response.getStatusCode().value();
                    if (status == 429) {
                      throw new InterpreterUnavailableException(
                          Reason.RATE_LIMITED,
                          "Gemini answered HTTP 429",
                          retryAfter(response.getHeaders(), text),
                          null);
                    }
                    if (status < 200 || status >= 300) {
                      throw new InterpreterUnavailableException(
                          Reason.HTTP_ERROR, "Gemini answered HTTP " + status);
                    }
                    return text;
                  });
    } catch (InterpreterUnavailableException failure) {
      throw failure;
    } catch (RestClientException failure) {
      throw new InterpreterUnavailableException(
          timedOut(failure) ? Reason.TIMEOUT : Reason.TRANSPORT,
          "Gemini is unavailable",
          null,
          failure);
    }
    return read(answer);
  }

  private ObjectNode body(StructuredRequest request) {
    ObjectNode body = json.createObjectNode();
    body.putObject("systemInstruction")
        .putArray("parts")
        .addObject()
        .put("text", request.systemInstruction());
    ObjectNode content = body.putArray("contents").addObject().put("role", "user");
    var parts = content.putArray("parts");
    parts.addObject().put("text", request.userText());
    if (request.image() != null) {
      parts
          .addObject()
          .putObject("inlineData")
          .put("mimeType", request.image().mediaType())
          .put("data", Base64.getEncoder().encodeToString(request.image().data()));
    }
    ObjectNode generation = body.putObject("generationConfig");
    generation.put("responseMimeType", "application/json");
    generation.set("responseJsonSchema", request.schema());
    generation.put("maxOutputTokens", request.maxOutputTokens());
    generation.putObject("thinkingConfig").put("thinkingLevel", properties.thinkingLevel());
    if (request.image() != null) {
      generation.put("mediaResolution", properties.mediaResolution());
    }
    return body;
  }

  private StructuredResult read(String answer) {
    JsonNode root;
    try {
      root = json.readTree(answer);
    } catch (JacksonException broken) {
      throw new InterpreterUnavailableException(Reason.INVALID_OUTPUT, "Gemini sent no JSON");
    }
    if (!root.path("promptFeedback").path("blockReason").isMissingNode()) {
      throw new InterpreterUnavailableException(Reason.BLOCKED, "Gemini blocked the prompt");
    }
    JsonNode candidate = root.path("candidates").path(0);
    if (candidate.isMissingNode()) {
      throw new InterpreterUnavailableException(Reason.INVALID_OUTPUT, "Gemini sent no candidate");
    }
    String finish = candidate.path("finishReason").asString("");
    if (BLOCKED.contains(finish)) {
      throw new InterpreterUnavailableException(Reason.BLOCKED, "Gemini stopped: " + finish);
    }
    if (!finish.isEmpty() && !finish.equals("STOP")) {
      throw new InterpreterUnavailableException(Reason.INVALID_OUTPUT, "Gemini stopped: " + finish);
    }
    StringBuilder text = new StringBuilder();
    for (JsonNode part : candidate.path("content").path("parts")) {
      if (!part.path("thought").asBoolean(false) && part.path("text").isString()) {
        text.append(part.path("text").asString());
      }
    }
    if (text.isEmpty()) {
      throw new InterpreterUnavailableException(Reason.INVALID_OUTPUT, "Gemini sent no text");
    }
    JsonNode usage = root.path("usageMetadata");
    return new StructuredResult(
        text.toString(),
        new LlmUsage(
            count(usage.path("promptTokenCount")),
            count(usage.path("candidatesTokenCount")),
            count(usage.path("thoughtsTokenCount"))));
  }

  /**
   * The {@code Retry-After} header, or the {@code RetryInfo.retryDelay} Gemini puts in the body.
   */
  private Duration retryAfter(HttpHeaders headers, String body) {
    String header = headers.getFirst(HttpHeaders.RETRY_AFTER);
    if (header != null && header.strip().matches("\\d+")) {
      return Duration.ofSeconds(Long.parseLong(header.strip()));
    }
    try {
      for (JsonNode detail : json.readTree(body).path("error").path("details")) {
        Matcher delay = DELAY.matcher(detail.path("retryDelay").asString(""));
        if (delay.matches()) {
          return Duration.ofMillis(Math.round(Double.parseDouble(delay.group(1)) * 1000));
        }
      }
    } catch (JacksonException notJson) {
      // no delay to honor
    }
    return null;
  }

  private static Integer count(JsonNode node) {
    return node.isNumber() ? node.intValue() : null;
  }

  private static boolean timedOut(Throwable failure) {
    for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
      if (cause instanceof HttpTimeoutException || cause instanceof InterruptedIOException) {
        return true;
      }
    }
    return false;
  }
}
