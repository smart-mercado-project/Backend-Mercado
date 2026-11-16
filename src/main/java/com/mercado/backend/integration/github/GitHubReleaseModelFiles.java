package com.mercado.backend.integration.github;

import com.mercado.backend.capture.application.port.ModelFilesUnavailableException;
import com.mercado.backend.capture.application.port.ProduceModelFiles;
import java.net.URI;
import java.net.http.HttpClient;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;

/**
 * Produce models published as releases of a private GitHub repository, one release per model
 * version. Asking the API for a release asset as {@code application/octet-stream} answers with a
 * redirect to a signed, credential-free link; that link is what the app receives, so the file never
 * passes through this server and the token never leaves it.
 */
@Component
@ConditionalOnProperty(name = "app.capture.produce-model.store", havingValue = "github")
public class GitHubReleaseModelFiles implements ProduceModelFiles {
  private static final String API_VERSION = "2022-11-28";

  private final GitHubProperties properties;
  private final RestClient http;
  private final Map<String, Long> assetIds = new ConcurrentHashMap<>();

  public GitHubReleaseModelFiles(GitHubProperties properties) {
    if (properties.token() == null || properties.token().isBlank()) {
      throw new IllegalStateException(
          "GITHUB_MODELS_TOKEN is required when PRODUCE_MODEL_STORE=github");
    }
    // The JDK client never follows redirects unless told to: the redirect is the answer here.
    HttpClient client =
        HttpClient.newBuilder()
            .connectTimeout(properties.timeout())
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
    JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(client);
    requestFactory.setReadTimeout(properties.timeout());
    this.properties = properties;
    this.http =
        RestClient.builder()
            .requestFactory(requestFactory)
            .baseUrl(properties.baseUrl())
            .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + properties.token())
            .defaultHeader("X-GitHub-Api-Version", API_VERSION)
            .defaultHeader(HttpHeaders.USER_AGENT, "Mercado-Backend")
            .build();
  }

  @Override
  public URI downloadLink(String version) {
    long assetId = assetIds.computeIfAbsent(version, this::findAsset);
    try {
      return http.get()
          .uri(
              "/repos/{owner}/{repository}/releases/assets/{id}",
              properties.owner(),
              properties.repository(),
              assetId)
          .accept(MediaType.APPLICATION_OCTET_STREAM)
          .exchange(
              (request, response) -> {
                URI location = response.getHeaders().getLocation();
                if (!response.getStatusCode().is3xxRedirection() || location == null) {
                  throw new ModelFilesUnavailableException(
                      "GitHub answered " + response.getStatusCode().value() + " for the asset");
                }
                return location;
              });
    } catch (RestClientException exception) {
      throw new ModelFilesUnavailableException("GitHub asset request failed", exception);
    }
  }

  private long findAsset(String version) {
    JsonNode release;
    try {
      release =
          http.get()
              .uri(
                  "/repos/{owner}/{repository}/releases/tags/{tag}",
                  properties.owner(),
                  properties.repository(),
                  version)
              .accept(MediaType.parseMediaType("application/vnd.github+json"))
              .retrieve()
              .body(JsonNode.class);
    } catch (RestClientException exception) {
      throw new ModelFilesUnavailableException("GitHub release request failed", exception);
    }
    return release
        .path("assets")
        .valueStream()
        .filter(asset -> properties.asset().equals(asset.path("name").asString(null)))
        .map(asset -> asset.path("id").asLong())
        .findFirst()
        .orElseThrow(
            () ->
                new ModelFilesUnavailableException(
                    "release " + version + " has no asset " + properties.asset()));
  }
}
