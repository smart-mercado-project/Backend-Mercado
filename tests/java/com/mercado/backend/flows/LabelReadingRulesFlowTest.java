package com.mercado.backend.flows;

import static org.assertj.core.api.Assertions.assertThat;

import com.mercado.backend.support.IntegrationTestSupport;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/** POST /api/capture/label-readings with the default configuration: deterministic rules only. */
class LabelReadingRulesFlowTest extends IntegrationTestSupport {
  private static final String READINGS = "/api/capture/label-readings";

  @Test
  void readsAShelfLabelWithTheRulesAndStoresNothing() {
    TestUser user = registerUser();

    ResponseEntity<Map> response =
        request(HttpMethod.POST, READINGS, biscuitLabel(), user, Map.class);
    Json reading = get(response);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
    assertThat(response.getHeaders().getFirst("Server-Timing"))
        .contains("rules;dur=", "total;dur=")
        .doesNotContain("model;");
    assertThat(reading.string("interpreter")).isEqualTo("RULES");
    assertThat(reading.string("interpreterVersion")).isEqualTo("rules-1");
    assertThat(reading.string("confidence")).isEqualTo("HIGH");
    assertThat(reading.at("prices"))
        .isEqualTo(List.of(Map.of("amount", "4.79", "type", "REGULAR", "selected", true)));
    assertThat(reading.at("unitPrice")).isEqualTo(Map.of("amount", "23.95", "unit", "KG"));
    assertThat(reading.string("product.name")).isEqualTo("Biscoito Amanteigado Triplo");
    assertThat(reading.string("product.brand")).isEqualTo("Vitarella");
    assertThat(reading.at("product.packageContent"))
        .isEqualTo(Map.of("quantity", "200", "unit", "G"));
    assertThat(reading.string("gtin")).isEqualTo("7896213004576");
    assertThat(reading.string("priceConsistency")).isEqualTo("MATCHES");
    assertThat(reading.body()).doesNotContainKey("productMatch");
    assertThat(reading.list("warnings")).isEmpty();
  }

  @Test
  void readsAProduceSign() {
    Json reading =
        post(
            READINGS,
            Map.of(
                "kind",
                "PRODUCE_SIGN",
                "lines",
                List.of(line("TOMATE ITALIANO R$ 7,49 KG", 0, 30))),
            registerUser());

    assertThat(reading.string("product.name")).isEqualTo("Tomate Italiano");
    assertThat(reading.at("unitPrice")).isEqualTo(Map.of("amount", "7.49", "unit", "KG"));
    assertThat(reading.body()).doesNotContainKeys("gtin", "productMatch");
  }

  @Test
  void autoTellsAShelfLabelFromAProduceSignAndNamesTheProduce() {
    TestUser user = registerUser();
    Map<String, Object> shelf = biscuitLabel();
    shelf.put("kind", "AUTO");

    Json label = post(READINGS, shelf, user);
    Json sign =
        post(
            READINGS,
            Map.of("kind", "AUTO", "lines", List.of(line("TOMATE ITALIANO R$ 7,49 KG", 0, 30))),
            user);

    assertThat(label.string("kind")).isEqualTo("SHELF_LABEL");
    assertThat(label.body()).doesNotContainKey("produceMatch");
    assertThat(sign.string("kind")).isEqualTo("PRODUCE_SIGN");
    assertThat(sign.at("produceMatch"))
        .isEqualTo(
            Map.of("slug", "tomate-italiano", "name", "Tomate italiano", "species", "tomate"));
  }

  @Test
  void aSignWithoutAUnitUsesTheUnitTheProduceIsSoldBy() {
    Json sign =
        post(
            READINGS,
            Map.of("kind", "PRODUCE_SIGN", "lines", List.of(line("ALFACE CRESPA R$ 3,49", 0, 30))),
            registerUser());

    assertThat(sign.string("produceMatch.slug")).isEqualTo("alface-crespa");
    assertThat(sign.at("unitPrice")).isEqualTo(Map.of("amount", "3.49", "unit", "UNIT"));
    assertThat(sign.string("confidence")).isEqualTo("MEDIUM");
  }

  @Test
  void nothingReadableIsAnAnswerNotAnError() {
    Json reading =
        post(
            READINGS,
            Map.of("kind", "SHELF_LABEL", "lines", List.of(line("OFERTA", 0, 30))),
            registerUser());

    assertThat(reading.status()).isEqualTo(HttpStatus.OK);
    assertThat(reading.string("confidence")).isEqualTo("NONE");
    assertThat(reading.list("prices")).isEmpty();
  }

  @Test
  void anUnknownScannedProductIsReadWithoutTheCheck() {
    Map<String, Object> body = biscuitLabel();
    body.put("context", Map.of("skuId", UUID.randomUUID().toString()));

    Json reading = post(READINGS, body, registerUser());

    assertThat(reading.status()).isEqualTo(HttpStatus.OK);
    assertThat(reading.string("prices.0.amount")).isEqualTo("4.79");
    assertThat(reading.body()).doesNotContainKeys("productMatch", "catalogProduct");
  }

  @Test
  void rejectsInvalidRequests() {
    TestUser user = registerUser();
    List<Map<String, Object>> sixtyOne = new ArrayList<>();
    for (int i = 0; i < 61; i++) {
      sixtyOne.add(line("LINHA " + i, i * 10, 8));
    }
    Map<String, Object> notBase64 = biscuitLabel();
    notBase64.put("image", Map.of("mediaType", "image/jpeg", "data", "not base64!"));
    Map<String, Object> tooLarge = biscuitLabel();
    tooLarge.put("image", Map.of("mediaType", "image/jpeg", "data", "A".repeat(546_204)));
    Map<String, Object> gif = biscuitLabel();
    gif.put("image", Map.of("mediaType", "image/gif", "data", "AAAA"));

    assertThat(
            post(READINGS, Map.of("kind", "RECEIPT", "lines", List.of(line("X", 0, 9))), user)
                .code())
        .isEqualTo("VALIDATION_FAILED");
    assertThat(post(READINGS, Map.of("kind", "SHELF_LABEL", "lines", List.of()), user).code())
        .isEqualTo("VALIDATION_FAILED");
    assertThat(post(READINGS, Map.of("kind", "SHELF_LABEL", "lines", sixtyOne), user).code())
        .isEqualTo("VALIDATION_FAILED");
    assertThat(
            post(
                    READINGS,
                    Map.of("kind", "SHELF_LABEL", "lines", List.of(line("X".repeat(201), 0, 9))),
                    user)
                .code())
        .isEqualTo("VALIDATION_FAILED");
    assertThat(
            post(
                    READINGS,
                    Map.of(
                        "kind",
                        "SHELF_LABEL",
                        "lines",
                        List.of(Map.of("text", "R$ 4,79", "box", Map.of("left", 0, "top", 0)))),
                    user)
                .code())
        .isEqualTo("VALIDATION_FAILED");
    Map<String, Object> letters = biscuitLabel();
    letters.put("printedBarcode", "78962130A4576");
    assertThat(post(READINGS, letters, user).code()).isEqualTo("VALIDATION_FAILED");
    assertThat(post(READINGS, gif, user).code()).isEqualTo("VALIDATION_FAILED");
    assertThat(post(READINGS, tooLarge, user).code()).isEqualTo("VALIDATION_FAILED");
    assertThat(post(READINGS, notBase64, user).code()).isEqualTo("INVALID_LABEL_IMAGE");
  }

  @Test
  void requiresAuthentication() {
    assertThat(post(READINGS, biscuitLabel(), null).status()).isEqualTo(HttpStatus.UNAUTHORIZED);
  }

  private static Map<String, Object> biscuitLabel() {
    Map<String, Object> body = new HashMap<>();
    body.put("kind", "SHELF_LABEL");
    body.put(
        "lines",
        List.of(
            line("BISC AMANT TRIPLO VITARELLA 200G", 8, 18),
            line("R$ 4,79", 40, 44),
            line("R$ 23,95/kg 7896213004576", 96, 14)));
    return body;
  }

  private static Map<String, Object> line(String text, int top, int height) {
    return Map.of(
        "text", text, "box", Map.of("left", 10, "top", top, "width", 300, "height", height));
  }

  private static Json get(ResponseEntity<Map> response) {
    @SuppressWarnings("unchecked")
    Map<String, Object> body = response.getBody();
    return new Json(HttpStatus.valueOf(response.getStatusCode().value()), body);
  }
}
