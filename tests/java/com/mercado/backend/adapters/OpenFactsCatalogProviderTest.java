package com.mercado.backend.adapters;

import static org.assertj.core.api.Assertions.assertThat;

import com.mercado.backend.catalog.application.port.LookupOutcome;
import com.mercado.backend.catalog.model.Gtin;
import com.mercado.backend.integration.openfacts.OpenFactsCatalogProvider;
import com.mercado.backend.integration.openfacts.OpenFactsProperties;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** Exercises the adapter over real HTTP against a local server that serves recorded responses. */
class OpenFactsCatalogProviderTest {
  private static final String COFFEE = "7896089012019";
  private static final String UNKNOWN = "7891234567895";
  private static final long TIMEOUT_MS = 500;

  private HttpServer server;
  private final Map<String, Behavior> behaviors = new ConcurrentHashMap<>();
  private final Map<String, String> userAgents = new ConcurrentHashMap<>();
  private final Map<String, String> queries = new ConcurrentHashMap<>();

  enum Behavior {
    FOUND,
    NOT_FOUND,
    UNAVAILABLE,
    SLOW,
    /** Answers "found" after a short wait that fits the timeout. */
    FOUND_AFTER_A_WHILE,
    /** Answers "not found" after a short wait that fits the timeout. */
    NOT_FOUND_AFTER_A_WHILE
  }

  private static final long A_WHILE_MS = 300;

  @BeforeEach
  void startServer() throws IOException {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    // One thread per exchange, so a slow database does not hold the others' answers.
    server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
    for (String database : List.of("food", "products")) {
      server.createContext("/" + database, exchange -> answer(database, exchange));
    }
    server.start();
  }

  @AfterEach
  void stopServer() {
    server.stop(0);
  }

  @Test
  void aMatchInTheFirstDatabaseDoesNotWaitForTheOthers() {
    behaviors.put("food", Behavior.FOUND);
    behaviors.put("products", Behavior.SLOW);

    OpenFactsCatalogProvider provider = provider();
    long started = System.nanoTime();
    LookupOutcome outcome = provider.findByGtin(Gtin.parse(COFFEE));

    assertThat(elapsedMs(started)).isLessThan(A_WHILE_MS);
    assertThat(outcome.product()).isPresent();
    assertThat(outcome.product().get().sourceCode()).isEqualTo("food");
    assertThat(outcome.sourcesWithoutMatch()).isEmpty();
    assertThat(outcome.sourcesFailed()).isEmpty();
    assertThat(userAgents).containsEntry("food", "Mercado/test (tests@example.test)");
    assertThat(queries.get("food")).contains("fields=code,product_name");
  }

  @Test
  void databasesAreAskedAtOnce() {
    behaviors.put("food", Behavior.NOT_FOUND_AFTER_A_WHILE);
    behaviors.put("products", Behavior.FOUND_AFTER_A_WHILE);

    OpenFactsCatalogProvider provider = provider();
    long started = System.nanoTime();
    LookupOutcome outcome = provider.findByGtin(Gtin.parse(COFFEE));

    // In turn it would take two waits; at once, about one.
    assertThat(elapsedMs(started)).isLessThan(2 * A_WHILE_MS);
    assertThat(outcome.product().orElseThrow().sourceCode()).isEqualTo("products");
    assertThat(outcome.sourcesWithoutMatch()).containsExactly("food");
  }

  @Test
  void aLaterMatchWaitsForAnEarlierDatabaseToAnswer() {
    behaviors.put("food", Behavior.FOUND_AFTER_A_WHILE);
    behaviors.put("products", Behavior.FOUND);

    LookupOutcome outcome = provider().findByGtin(Gtin.parse(COFFEE));

    assertThat(outcome.product().orElseThrow().sourceCode()).isEqualTo("food");
  }

  @Test
  void aMatchThatArrivedInTimeWinsOverADatabaseThatDidNotAnswer() {
    behaviors.put("food", Behavior.SLOW);
    behaviors.put("products", Behavior.FOUND);

    LookupOutcome outcome = provider().findByGtin(Gtin.parse(COFFEE));

    assertThat(outcome.product().orElseThrow().sourceCode()).isEqualTo("products");
    assertThat(outcome.sourcesFailed()).containsExactly("food");
  }

  @Test
  void laterDatabaseMatchReportsEarlierMisses() {
    behaviors.put("food", Behavior.NOT_FOUND);
    behaviors.put("products", Behavior.FOUND);

    LookupOutcome outcome = provider().findByGtin(Gtin.parse(COFFEE));

    assertThat(outcome.product().orElseThrow().sourceCode()).isEqualTo("products");
    assertThat(outcome.sourcesWithoutMatch()).containsExactly("food");
  }

  @Test
  void unavailableAndSlowDatabasesAreReportedAsFailuresWithinTheTimeout() {
    behaviors.put("food", Behavior.UNAVAILABLE);
    behaviors.put("products", Behavior.SLOW);

    OpenFactsCatalogProvider provider = provider();
    long started = System.nanoTime();
    LookupOutcome outcome = provider.findByGtin(Gtin.parse(COFFEE));

    assertThat(elapsedMs(started)).isLessThan(TIMEOUT_MS + 250);
    assertThat(outcome.product()).isEmpty();
    assertThat(outcome.sourcesFailed()).containsExactly("food", "products");
  }

  @Test
  void unknownCodeIsANormalMiss() {
    behaviors.put("food", Behavior.NOT_FOUND);
    behaviors.put("products", Behavior.NOT_FOUND);

    LookupOutcome outcome = provider().findByGtin(Gtin.parse(UNKNOWN));

    assertThat(outcome.product()).isEmpty();
    assertThat(outcome.sourcesWithoutMatch()).containsExactly("food", "products");
    assertThat(outcome.sourcesFailed()).isEmpty();
  }

  @Test
  void registersEachDatabaseWithItsLicense() {
    assertThat(provider().sources())
        .extracting(source -> source.code() + " " + source.licenseName())
        .containsExactly("food ODbL 1.0", "products ODbL 1.0");
  }

  private static long elapsedMs(long started) {
    return (System.nanoTime() - started) / 1_000_000;
  }

  private OpenFactsCatalogProvider provider() {
    String base = "http://127.0.0.1:" + server.getAddress().getPort();
    OpenFactsProperties properties =
        new OpenFactsProperties(
            "Mercado/test (tests@example.test)",
            Duration.ofMillis(TIMEOUT_MS),
            List.of(
                new OpenFactsProperties.Database("food", "Food", base + "/food", null, null),
                new OpenFactsProperties.Database(
                    "products", "Products", base + "/products", null, null)),
            new OpenFactsProperties.Import(null, "en:brazil"));
    return new OpenFactsCatalogProvider(properties, JsonMapper.builder().build());
  }

  private void answer(String database, HttpExchange exchange) throws IOException {
    userAgents.put(database, exchange.getRequestHeaders().getFirst("User-Agent"));
    queries.put(database, exchange.getRequestURI().getQuery());
    switch (behaviors.getOrDefault(database, Behavior.NOT_FOUND)) {
      case FOUND -> send(exchange, 200, fixture("coffee-pilao-500g"));
      case NOT_FOUND -> send(exchange, 404, fixture("not-found"));
      case UNAVAILABLE -> send(exchange, 503, "Service Unavailable");
      case SLOW -> {
        pause(1500);
        send(exchange, 200, fixture("coffee-pilao-500g"));
      }
      case FOUND_AFTER_A_WHILE -> {
        pause(A_WHILE_MS);
        send(exchange, 200, fixture("coffee-pilao-500g"));
      }
      case NOT_FOUND_AFTER_A_WHILE -> {
        pause(A_WHILE_MS);
        send(exchange, 404, fixture("not-found"));
      }
    }
  }

  private static void pause(long ms) {
    try {
      Thread.sleep(ms);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
    }
  }

  private static void send(HttpExchange exchange, int status, String body) throws IOException {
    byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
    try {
      exchange.sendResponseHeaders(status, bytes.length);
      exchange.getResponseBody().write(bytes);
    } catch (IOException clientGone) {
      // The client timed out and closed the connection.
    } finally {
      exchange.close();
    }
  }

  private static String fixture(String name) throws IOException {
    try (InputStream input =
        OpenFactsCatalogProviderTest.class.getResourceAsStream("/openfacts/" + name + ".json")) {
      return new String(input.readAllBytes(), StandardCharsets.UTF_8);
    }
  }
}
