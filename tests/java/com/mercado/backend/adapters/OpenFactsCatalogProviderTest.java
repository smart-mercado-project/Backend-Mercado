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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** Exercises the adapter over real HTTP against a local server that serves recorded responses. */
class OpenFactsCatalogProviderTest {
  private static final String COFFEE = "7896089012019";
  private static final String UNKNOWN = "7891234567895";

  private HttpServer server;
  private final Map<String, Behavior> behaviors = new ConcurrentHashMap<>();
  private final Map<String, String> userAgents = new ConcurrentHashMap<>();
  private final Map<String, String> queries = new ConcurrentHashMap<>();

  enum Behavior {
    FOUND,
    NOT_FOUND,
    UNAVAILABLE,
    SLOW
  }

  @BeforeEach
  void startServer() throws IOException {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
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
  void firstDatabaseMatchStopsTheChain() {
    behaviors.put("food", Behavior.FOUND);

    LookupOutcome outcome = provider().findByGtin(Gtin.parse(COFFEE));

    assertThat(outcome.product()).isPresent();
    assertThat(outcome.product().get().sourceCode()).isEqualTo("food");
    assertThat(outcome.sourcesWithoutMatch()).isEmpty();
    assertThat(userAgents).containsEntry("food", "Mercado/test (tests@example.test)");
    assertThat(userAgents).doesNotContainKey("products");
    assertThat(queries.get("food")).contains("fields=code,product_name");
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
  void unavailableAndSlowDatabasesAreReportedAsFailures() {
    behaviors.put("food", Behavior.UNAVAILABLE);
    behaviors.put("products", Behavior.SLOW);

    LookupOutcome outcome = provider().findByGtin(Gtin.parse(COFFEE));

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

  private OpenFactsCatalogProvider provider() {
    String base = "http://127.0.0.1:" + server.getAddress().getPort();
    OpenFactsProperties properties =
        new OpenFactsProperties(
            "Mercado/test (tests@example.test)",
            Duration.ofMillis(500),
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
        try {
          Thread.sleep(1500);
        } catch (InterruptedException interrupted) {
          Thread.currentThread().interrupt();
        }
        send(exchange, 200, fixture("coffee-pilao-500g"));
      }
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
