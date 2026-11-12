package com.mercado.backend.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.mercado.backend.capture.application.ProduceModel;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** Reading and checking a model bundle's metadata. */
class ProduceModelTest {
  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final String LABELS = "[\"banana\", \"maca\", \"other\"]";

  private static String manifest(String name, String sha256, String notFound, double preselect) {
    return """
        {"name": "%s", "sha256": "%s", "size_bytes": 1000, "not_found": "%s",
         "input": {"name": "image", "dtype": "uint8", "shape": ["batch", 224, 224, 3],
                   "layout": "NHWC, RGB", "resize": "whole photo to 224x224"},
         "thresholds": {"preselect": %s, "suggest": 0.2}}"""
        .formatted(name, sha256, notFound, preselect);
  }

  private static final String SHA = "a".repeat(64);

  @Test
  void readsAManifestAndItsLabels() {
    ProduceModel model =
        ProduceModel.parse(JSON, manifest("produce-v1", SHA, "other", 0.6), LABELS);

    assertThat(model.version()).isEqualTo("produce-v1");
    assertThat(model.labels()).containsExactly("banana", "maca", "other");
    assertThat(model.input().shape())
        .as("without the batch dimension")
        .containsExactly(224, 224, 3);
    assertThat(model.thresholds()).isEqualTo(new ProduceModel.Thresholds(0.6, 0.2));
  }

  @Test
  void rejectsAMalformedBundle() {
    assertThatThrownBy(
            () -> ProduceModel.parse(JSON, manifest("Produce V1", SHA, "other", 0.6), LABELS))
        .hasMessageContaining("version");
    assertThatThrownBy(
            () -> ProduceModel.parse(JSON, manifest("produce-v1", "abc", "other", 0.6), LABELS))
        .hasMessageContaining("sha256");
    assertThatThrownBy(
            () -> ProduceModel.parse(JSON, manifest("produce-v1", SHA, "nada", 0.6), LABELS))
        .hasMessageContaining("not-found");
    assertThatThrownBy(
            () -> ProduceModel.parse(JSON, manifest("produce-v1", SHA, "other", 0.1), LABELS))
        .hasMessageContaining("thresholds");
    assertThatThrownBy(
            () ->
                ProduceModel.parse(
                    JSON, manifest("produce-v1", SHA, "other", 0.6), "[\"banana\", \"banana\"]"))
        .hasMessageContaining("distinct");
  }
}
