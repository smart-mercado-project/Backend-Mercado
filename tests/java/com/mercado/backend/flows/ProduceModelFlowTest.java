package com.mercado.backend.flows;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.InstanceOfAssertFactories.LIST;

import com.mercado.backend.support.FakeProduceModelFiles;
import com.mercado.backend.support.IntegrationTestSupport;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.TestPropertySource;

/** GET /api/capture/models/produce and its download link, with a programmable model store. */
@Import(ProduceModelFlowTest.FakeStoreConfig.class)
@TestPropertySource(properties = "app.capture.produce-model.store=fake")
class ProduceModelFlowTest extends IntegrationTestSupport {
  private static final String MODEL = "/api/capture/models/produce";

  @Autowired FakeProduceModelFiles store;

  @TestConfiguration
  static class FakeStoreConfig {
    @Bean
    FakeProduceModelFiles fakeProduceModelFiles() {
      return new FakeProduceModelFiles();
    }
  }

  @AfterEach
  void restoreStore() {
    store.failing(false);
  }

  @Test
  void describesTheActiveModelForTheApp() {
    ResponseEntity<Map> response = request(HttpMethod.GET, MODEL, null, registerUser(), Map.class);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(response.getHeaders().getCacheControl()).contains("max-age=86400", "private");
    Map<String, Object> model = response.getBody();
    assertThat(model)
        .containsEntry("version", "produce-v1")
        .containsEntry("downloadPath", MODEL + "/produce-v1/download")
        .containsEntry("notFoundLabel", "other");
    assertThat((String) model.get("sha256")).matches("[0-9a-f]{64}");
    assertThat(((Number) model.get("sizeBytes")).longValue()).isPositive();
    assertThat(model.get("labels")).asInstanceOf(LIST).hasSize(31).contains("banana", "other");
    assertThat(model.get("input"))
        .isEqualTo(
            Map.of(
                "name",
                "image",
                "dtype",
                "uint8",
                "shape",
                List.of(224, 224, 3),
                "layout",
                "NHWC, RGB",
                "resize",
                "whole photo to 224x224 (bilinear, aspect ratio not kept, no crop)"));
    assertThat(model.get("thresholds")).isEqualTo(Map.of("preselect", 0.2, "suggest", 0.2));
  }

  @Test
  @SuppressWarnings("unchecked")
  void everyModelLabelIsAProduceSpeciesExceptNotFound() {
    TestUser user = registerUser();
    Json model = get(MODEL, user);
    Set<String> species = new HashSet<>();
    for (Object item : get("/api/capture/produce", user).list("items")) {
      species.add((String) ((Map<String, Object>) item).get("species"));
    }

    List<Object> labels = model.list("labels");
    assertThat(labels).contains(model.string("notFoundLabel"));
    assertThat(labels.stream().filter(label -> !label.equals(model.string("notFoundLabel"))))
        .allSatisfy(label -> assertThat(species).contains((String) label));
  }

  @Test
  void linksTheActiveVersionForDownload() {
    ResponseEntity<Map> response =
        request(HttpMethod.GET, MODEL + "/produce-v1/download", null, registerUser(), Map.class);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
    assertThat(response.getBody())
        .isEqualTo(Map.of("url", FakeProduceModelFiles.LINK, "expiresInSeconds", 300));
  }

  @Test
  void anotherVersionIsNotFound() {
    Json response = get(MODEL + "/produce-v0/download", registerUser());

    assertThat(response.status()).isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(response.code()).isEqualTo("PRODUCE_MODEL_NOT_FOUND");
  }

  @Test
  void aFailingStoreIsReportedAsUnavailable() {
    store.failing(true);

    Json response = get(MODEL + "/produce-v1/download", registerUser());

    assertThat(response.status()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    assertThat(response.code()).isEqualTo("PRODUCE_MODEL_UNAVAILABLE");
  }

  @Test
  void requiresAuthentication() {
    assertThat(get(MODEL, null).status()).isEqualTo(HttpStatus.UNAUTHORIZED);
    assertThat(get(MODEL + "/produce-v1/download", null).status())
        .isEqualTo(HttpStatus.UNAUTHORIZED);
  }
}
