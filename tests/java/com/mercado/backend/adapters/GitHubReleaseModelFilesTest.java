package com.mercado.backend.adapters;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.mercado.backend.capture.application.port.ModelFilesUnavailableException;
import com.mercado.backend.integration.github.GitHubProperties;
import com.mercado.backend.integration.github.GitHubReleaseModelFiles;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The GitHub release store over real HTTP against a local server shaped like the GitHub API. */
class GitHubReleaseModelFilesTest {
  private static final String TAG = "/repos/acme/models/releases/tags/produce-v1";
  private static final String ASSET = "/repos/acme/models/releases/assets/9";
  private static final String SIGNED = "https://objects.example/model.onnx?sig=abc";
  private static final String RELEASE =
      """
      {"tag_name":"produce-v1","assets":[
        {"id":7,"name":"labels.json"},{"id":9,"name":"model.onnx"}]}""";

  private HttpServer server;
  private final Map<String, Answer> answers = new ConcurrentHashMap<>();
  private final List<Request> requests = new CopyOnWriteArrayList<>();

  private record Answer(int status, String body, String location) {}

  private record Request(String path, String authorization, String accept, String apiVersion) {}

  @BeforeEach
  void startServer() throws IOException {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext("/", this::serve);
    server.start();
    answers.put(TAG, new Answer(200, RELEASE, null));
    answers.put(ASSET, new Answer(302, "", SIGNED));
  }

  @AfterEach
  void stopServer() {
    server.stop(0);
  }

  @Test
  void returnsTheSignedLinkWithoutFollowingIt() {
    URI link = store().downloadLink("produce-v1");

    assertThat(link).isEqualTo(URI.create(SIGNED));
    assertThat(requests).extracting(Request::path).containsExactly(TAG, ASSET);
    assertThat(requests)
        .allSatisfy(
            request -> {
              assertThat(request.authorization()).isEqualTo("Bearer test-token");
              assertThat(request.apiVersion()).isEqualTo("2022-11-28");
            });
    assertThat(requests.get(0).accept()).isEqualTo("application/vnd.github+json");
    assertThat(requests.get(1).accept()).isEqualTo("application/octet-stream");
  }

  @Test
  void looksTheAssetUpOncePerVersion() {
    GitHubReleaseModelFiles store = store();

    store.downloadLink("produce-v1");
    store.downloadLink("produce-v1");

    assertThat(requests).extracting(Request::path).containsExactly(TAG, ASSET, ASSET);
  }

  @Test
  void aReleaseWithoutTheModelFileIsUnavailable() {
    answers.put(TAG, new Answer(200, "{\"assets\":[{\"id\":7,\"name\":\"labels.json\"}]}", null));

    assertThatThrownBy(() -> store().downloadLink("produce-v1"))
        .isInstanceOf(ModelFilesUnavailableException.class)
        .hasMessageContaining("no asset model.onnx");
  }

  @Test
  void aMissingReleaseOrARejectedTokenIsUnavailable() {
    answers.put(TAG, new Answer(404, "{\"message\":\"Not Found\"}", null));
    assertThatThrownBy(() -> store().downloadLink("produce-v1"))
        .isInstanceOf(ModelFilesUnavailableException.class);

    answers.put(TAG, new Answer(401, "{\"message\":\"Bad credentials\"}", null));
    assertThatThrownBy(() -> store().downloadLink("produce-v1"))
        .isInstanceOf(ModelFilesUnavailableException.class)
        .hasMessageNotContaining("test-token");
  }

  @Test
  void anAssetAnswerWithoutARedirectIsUnavailable() {
    answers.put(ASSET, new Answer(500, "{}", null));

    assertThatThrownBy(() -> store().downloadLink("produce-v1"))
        .isInstanceOf(ModelFilesUnavailableException.class)
        .hasMessageContaining("500");
  }

  @Test
  void refusesToStartWithoutAToken() {
    assertThatThrownBy(() -> new GitHubReleaseModelFiles(properties(" ")))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("GITHUB_MODELS_TOKEN");
  }

  private GitHubReleaseModelFiles store() {
    return new GitHubReleaseModelFiles(properties("test-token"));
  }

  private GitHubProperties properties(String token) {
    return new GitHubProperties(
        token,
        "acme",
        "models",
        "model.onnx",
        "http://127.0.0.1:" + server.getAddress().getPort(),
        Duration.ofSeconds(2));
  }

  private void serve(HttpExchange exchange) throws IOException {
    String path = exchange.getRequestURI().getPath();
    requests.add(
        new Request(
            path,
            exchange.getRequestHeaders().getFirst("Authorization"),
            exchange.getRequestHeaders().getFirst("Accept"),
            exchange.getRequestHeaders().getFirst("X-GitHub-Api-Version")));
    Answer answer = answers.getOrDefault(path, new Answer(404, "{}", null));
    byte[] body = answer.body().getBytes(StandardCharsets.UTF_8);
    exchange.getResponseHeaders().add("Content-Type", "application/json");
    if (answer.location() != null) {
      exchange.getResponseHeaders().add("Location", answer.location());
    }
    exchange.sendResponseHeaders(answer.status(), body.length == 0 ? -1 : body.length);
    if (body.length > 0) {
      exchange.getResponseBody().write(body);
    }
    exchange.close();
  }
}
