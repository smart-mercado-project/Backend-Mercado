package com.mercado.backend.flows;

import static org.assertj.core.api.Assertions.assertThat;

import com.mercado.backend.support.FakeCatalogTestSupport;
import com.mercado.backend.support.FakeProductCatalogProvider;
import com.mercado.backend.support.FakeStructuredGenerationClient;
import com.mercado.backend.support.TestGtins;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.TestPropertySource;

/**
 * The model is asked only when it can change what the shopper sees: not when the catalog or the
 * produce list already names the product and the rules found a clear price.
 */
@Import(LabelReadingFlowTest.FakeModelConfig.class)
@TestPropertySource(
    properties = {
      "app.capture.interpreter=llm",
      "app.capture.llm.provider=fake",
      "app.capture.limits.user-hourly=100",
      "app.capture.limits.failure-threshold=1000"
    })
class LabelReadingModelGateFlowTest extends FakeCatalogTestSupport {
  private static final String READINGS = "/api/capture/label-readings";
  private static final String MODEL_ANSWER =
      """
      {"notALabel":false,"prices":[{"amount":"13.90","type":"REGULAR"}],
       "name":"Café Tradicional","brand":"Pilão","packageQuantity":"500","packageUnit":"G",
       "multibuy":false}
      """;

  @Autowired FakeStructuredGenerationClient model;

  @Test
  void theLabelOfAScannedProductWithAClearPriceSkipsTheModel() {
    TestUser user = registerUser();
    String marker = marker();
    model.answer(marker, MODEL_ANSWER);
    Map<String, Object> body = label(marker, TestGtins.next());
    body.put("context", Map.of("skuId", knownSkuId(user)));

    ResponseEntity<Map> response = request(HttpMethod.POST, READINGS, body, user, Map.class);

    assertThat(response.getBody()).containsEntry("interpreter", "RULES");
    assertThat(response.getBody()).containsKey("productMatch");
    assertThat(model.lastRequest(marker)).as("the model was not asked").isNull();
    assertThat(response.getHeaders().getFirst("Server-Timing"))
        .contains("rules;dur=", "total;dur=")
        .doesNotContain("model;");
  }

  @Test
  void aPrintedCodeTheCatalogKnowsSkipsTheModel() {
    TestUser user = registerUser();
    String barcode = coffee();
    get("/api/catalog/lookup?barcode=" + barcode, user);
    String marker = marker();
    model.answer(marker, MODEL_ANSWER);
    Map<String, Object> body = label(marker, TestGtins.next());
    body.put("printedBarcode", barcode);

    Json reading = post(READINGS, body, user);

    assertThat(reading.string("interpreter")).isEqualTo("RULES");
    assertThat(reading.string("catalogProduct.source")).isEqualTo("PRINTED_CODE");
    assertThat(reading.string("productMatch")).isEqualTo("MATCHES");
    assertThat(model.lastRequest(marker)).isNull();
  }

  @Test
  void aGtinInTheTextTheCatalogKnowsSkipsTheModel() {
    TestUser user = registerUser();
    String barcode = coffee();
    get("/api/catalog/lookup?barcode=" + barcode, user);
    String marker = marker();
    model.answer(marker, MODEL_ANSWER);

    Json reading = post(READINGS, label(marker, barcode), user);

    assertThat(reading.string("interpreter")).isEqualTo("RULES");
    assertThat(reading.string("catalogProduct.source")).isEqualTo("LABEL_TEXT");
    assertThat(model.lastRequest(marker)).isNull();
  }

  @Test
  void aKnownProductWithAnAmbiguousPriceStillAsksTheModel() {
    TestUser user = registerUser();
    String marker = marker();
    model.answer(marker, MODEL_ANSWER);
    Map<String, Object> body = new HashMap<>();
    body.put("kind", "SHELF_LABEL");
    body.put(
        "lines",
        List.of(
            line("CAFE TRADICIONAL PILAO 500G", 8, 18),
            line("R$ 13,90", 40, 44),
            line("R$ 12,90", 90, 42),
            line(marker, 140, 6)));
    body.put("context", Map.of("skuId", knownSkuId(user)));

    ResponseEntity<Map> response = request(HttpMethod.POST, READINGS, body, user, Map.class);

    assertThat(response.getBody()).containsEntry("interpreter", "LLM");
    assertThat(model.lastRequest(marker)).isNotNull();
    assertThat(response.getHeaders().getFirst("Server-Timing")).contains("model;dur=");
  }

  @Test
  void anUnknownProductAsksTheModel() {
    String marker = marker();
    model.answer(marker, MODEL_ANSWER);

    Json reading = post(READINGS, label(marker, TestGtins.next()), registerUser());

    assertThat(reading.string("interpreter")).isEqualTo("LLM");
    assertThat(model.lastRequest(marker)).isNotNull();
  }

  @Test
  void aSignTheProduceListMatchesSkipsTheModel() {
    String marker = marker();
    model.answer(marker, "{\"notALabel\":false,\"prices\":[],\"multibuy\":false}");

    Json reading =
        post(
            READINGS,
            Map.of(
                "kind",
                "PRODUCE_SIGN",
                "lines",
                List.of(line("TOMATE ITALIANO R$ 7,49 KG", 0, 30), line(marker, 60, 6))),
            registerUser());

    assertThat(reading.string("interpreter")).isEqualTo("RULES");
    assertThat(reading.string("produceMatch.slug")).isEqualTo("tomate-italiano");
    assertThat(model.lastRequest(marker)).isNull();
  }

  private String knownSkuId(TestUser user) {
    return get("/api/catalog/lookup?barcode=" + coffee(), user).string("sku.id");
  }

  private String coffee() {
    return externalProduct(
        FakeProductCatalogProvider.FOOD,
        "Café Tradicional",
        "Pilão",
        "500",
        "G",
        "pantry-coffee-and-tea");
  }

  private static String marker() {
    return "T" + System.nanoTime();
  }

  /** A shelf label whose price is clear, whose text prints the given GTIN and the marker. */
  private static Map<String, Object> label(String marker, String gtin) {
    Map<String, Object> body = new HashMap<>();
    body.put("kind", "SHELF_LABEL");
    body.put(
        "lines",
        List.of(
            line("CAFE TRADICIONAL PILAO 500G", 8, 18),
            line("R$ 13,90", 40, 44),
            line("R$ 27,80/kg " + gtin, 96, 14),
            line(marker, 120, 6)));
    return body;
  }

  private static Map<String, Object> line(String text, int top, int height) {
    return Map.of(
        "text", text, "box", Map.of("left", 10, "top", top, "width", 300, "height", height));
  }
}
