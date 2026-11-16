package com.mercado.backend.capture.application;

import java.util.HashSet;
import java.util.List;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The produce recognition model the app should run: the metadata of one bundle published by the
 * Mercado-ML repository ({@code manifest.json} and {@code labels.json}, copied unchanged).
 *
 * @param labels class slugs in the order of the model's output
 * @param notFoundLabel the class the app answers as "not found"
 */
public record ProduceModel(
    String version,
    String sha256,
    long sizeBytes,
    List<String> labels,
    String notFoundLabel,
    Input input,
    Thresholds thresholds) {
  private static final Pattern VERSION = Pattern.compile("^[a-z0-9]+(-[a-z0-9]+)*$");
  private static final Pattern SHA256 = Pattern.compile("^[0-9a-f]{64}$");

  /** What the app feeds the model: a photo resized as {@code resize} says. */
  public record Input(
      String name, String dtype, List<Integer> shape, String layout, String resize) {}

  /** Probabilities at which the app preselects the top class or lists a class as a suggestion. */
  public record Thresholds(double preselect, double suggest) {}

  public ProduceModel {
    if (version == null || !VERSION.matcher(version).matches()) {
      throw new IllegalArgumentException("model version must be a lowercase slug: " + version);
    }
    if (sha256 == null || !SHA256.matcher(sha256).matches()) {
      throw new IllegalArgumentException("model sha256 must be 64 lowercase hex characters");
    }
    if (sizeBytes <= 0) {
      throw new IllegalArgumentException("model size must be positive");
    }
    if (labels == null || labels.isEmpty() || new HashSet<>(labels).size() != labels.size()) {
      throw new IllegalArgumentException("model labels must be present and distinct");
    }
    if (!labels.contains(notFoundLabel)) {
      throw new IllegalArgumentException("the not-found label must be one of the labels");
    }
    if (thresholds == null
        || thresholds.suggest() <= 0
        || thresholds.suggest() > thresholds.preselect()
        || thresholds.preselect() > 1) {
      throw new IllegalArgumentException("thresholds must satisfy 0 < suggest <= preselect <= 1");
    }
    labels = List.copyOf(labels);
  }

  /** Reads a bundle's {@code manifest.json} and {@code labels.json}. */
  public static ProduceModel parse(JsonMapper json, String manifestJson, String labelsJson) {
    JsonNode manifest = json.readTree(manifestJson);
    JsonNode input = manifest.path("input");
    return new ProduceModel(
        manifest.path("name").asString(null),
        manifest.path("sha256").asString(null),
        manifest.path("size_bytes").asLong(0),
        json.readTree(labelsJson).valueStream().map(JsonNode::asString).toList(),
        manifest.path("not_found").asString(null),
        new Input(
            input.path("name").asString(null),
            input.path("dtype").asString(null),
            // The manifest names the batch dimension; the app sends one photo at a time.
            input.path("shape").valueStream().filter(JsonNode::isInt).map(JsonNode::asInt).toList(),
            input.path("layout").asString(null),
            input.path("resize").asString(null)),
        new Thresholds(
            manifest.path("thresholds").path("preselect").asDouble(0),
            manifest.path("thresholds").path("suggest").asDouble(0)));
  }
}
