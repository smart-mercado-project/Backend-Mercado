package com.mercado.backend.integration.github;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The private release store of produce models. The token is checked when the store starts, not
 * here, so environments that never enable it need none.
 *
 * @param token fine-grained token with read-only access to the repository's contents
 * @param asset name of the model file inside each release
 */
@ConfigurationProperties("app.capture.produce-model.github")
public record GitHubProperties(
    String token, String owner, String repository, String asset, String baseUrl, Duration timeout) {
  public GitHubProperties {
    if (owner == null || owner.isBlank()) {
      owner = "smart-mercado-project";
    }
    if (repository == null || repository.isBlank()) {
      repository = "Mercado-ML";
    }
    if (asset == null || asset.isBlank()) {
      asset = "model.onnx";
    }
    if (baseUrl == null || baseUrl.isBlank()) {
      baseUrl = "https://api.github.com";
    }
    if (timeout == null) {
      timeout = Duration.ofSeconds(5);
    }
  }
}
