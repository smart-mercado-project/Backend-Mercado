package com.mercado.backend.flows;

import static org.assertj.core.api.Assertions.assertThat;

import com.mercado.backend.capture.application.port.InterpreterUnavailableException.Reason;
import com.mercado.backend.integration.llm.StructuredRequest;
import com.mercado.backend.support.FakeStructuredGenerationClient;
import com.mercado.backend.support.IntegrationTestSupport;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.TestPropertySource;

/**
 * Label reading with the language-model interpreter, through the real prompt, JSON mapping and
 * validation, against a programmable model.
 */
@Import(LabelReadingFlowTest.FakeModelConfig.class)
@TestPropertySource(
    properties = {
      "app.capture.interpreter=llm",
      "app.capture.llm.provider=fake",
      "app.capture.limits.user-hourly=3",
      "app.capture.limits.failure-threshold=1000"
    })
class LabelReadingFlowTest extends IntegrationTestSupport {
  private static final String READINGS = "/api/capture/label-readings";

  @Autowired FakeStructuredGenerationClient model;

  @TestConfiguration
  static class FakeModelConfig {
    @Bean
    FakeStructuredGenerationClient fakeStructuredGenerationClient() {
      return new FakeStructuredGenerationClient();
    }
  }

  @Test
  void usesTheModelReadingAfterCheckingItAgainstTheText() {
    String marker = marker();
    model.answer(
        marker,
        """
        {"notALabel":false,
         "prices":[{"amount":"4.79","type":"REGULAR"},{"amount":"23.95","type":"REGULAR"}],
         "name":"Biscoito Amanteigado Triplo","brand":"Vitarella",
         "packageQuantity":"200","packageUnit":"G","barcode":"7896213004576","multibuy":false}
        """);
    Map<String, Object> body = biscuitLabel(marker);
    byte[] crop = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x00};
    body.put(
        "image",
        Map.of("mediaType", "image/jpeg", "data", Base64.getEncoder().encodeToString(crop)));

    ResponseEntity<Map> response =
        request(HttpMethod.POST, READINGS, body, registerUser(), Map.class);
    @SuppressWarnings("unchecked")
    Json reading =
        new Json(HttpStatus.valueOf(response.getStatusCode().value()), response.getBody());

    assertThat(response.getHeaders().getFirst("Server-Timing"))
        .contains("rules;dur=", "model;dur=", "total;dur=");
    assertThat(reading.string("interpreter")).isEqualTo("LLM");
    assertThat(reading.string("interpreterVersion")).isEqualTo("llm-label-2@fake/test-model");
    assertThat(reading.at("prices"))
        .as("23.95 is printed as the price per kg, so it is not a product price")
        .isEqualTo(List.of(Map.of("amount", "4.79", "type", "REGULAR", "selected", true)));
    assertThat(reading.at("unitPrice")).isEqualTo(Map.of("amount", "23.95", "unit", "KG"));
    assertThat(reading.string("product.name")).isEqualTo("Biscoito Amanteigado Triplo");
    assertThat(reading.string("gtin")).isEqualTo("7896213004576");
    assertThat(reading.string("priceConsistency")).isEqualTo("MATCHES");
    assertThat(reading.string("confidence")).isEqualTo("HIGH");

    StructuredRequest sent = model.lastRequest(marker);
    assertThat(sent.image().data()).isEqualTo(crop);
    assertThat(sent.userText()).contains("kind: SHELF_LABEL", "1 | 1.00 | R$ 4,79");
    assertThat(sent.systemInstruction()).contains("Brazilian supermarkets");
    assertThat(sent.schema().path("required").toString()).contains("prices");
  }

  @Test
  void askedToDecideTheModelsKindWins() {
    String marker = marker();
    model.answer(
        marker,
        """
        {"kind":"PRODUCE_SIGN","notALabel":false,
         "prices":[{"amount":"9.99","type":"REGULAR"}],
         "unitPrice":{"amount":"9.99","unit":"KG"},"name":"Tomate italiano","multibuy":false}
        """);

    Json reading =
        post(
            READINGS,
            Map.of("kind", "AUTO", "lines", List.of(line("R$ 9,99", 0, 40), line(marker, 50, 6))),
            registerUser());

    assertThat(model.lastRequest(marker).userText()).startsWith("kind: AUTO");
    assertThat(reading.string("interpreter")).isEqualTo("LLM");
    assertThat(reading.string("kind")).isEqualTo("PRODUCE_SIGN");
    assertThat(reading.string("produceMatch.slug")).isEqualTo("tomate-italiano");
    assertThat(reading.at("unitPrice")).isEqualTo(Map.of("amount", "9.99", "unit", "KG"));
  }

  @Test
  void aPriceTheTextDoesNotShowIsNeverPreselected() {
    String marker = marker();
    model.answer(
        marker,
        """
        {"notALabel":false,"prices":[{"amount":"4.99","type":"REGULAR"}],"multibuy":false}
        """);

    Json reading =
        post(
            READINGS,
            Map.of("kind", "SHELF_LABEL", "lines", List.of(line(marker + " BISCOITO", 0, 20))),
            registerUser());

    assertThat(reading.string("interpreter")).isEqualTo("LLM");
    assertThat(reading.at("prices"))
        .isEqualTo(List.of(Map.of("amount", "4.99", "type", "REGULAR", "selected", false)));
    assertThat(reading.list("warnings")).containsExactly("PRICE_NOT_IN_TEXT");
    assertThat(reading.string("confidence")).isEqualTo("LOW");
  }

  @Test
  void anUnusableAnswerFallsBackToTheRules() {
    String broken = marker();
    String timeout = marker();
    String rejected = marker();
    model.answer(broken, "Sorry, I cannot help with that.");
    model.fail(timeout, Reason.TIMEOUT);
    model.answer(rejected, "{\"notALabel\":true,\"prices\":[],\"multibuy\":false}");
    TestUser user = registerUser();

    for (String marker : List.of(broken, timeout, rejected)) {
      Json reading = post(READINGS, biscuitLabel(marker), user);
      assertThat(reading.string("interpreter")).as(marker).isEqualTo("RULES");
      assertThat(reading.string("confidence")).isEqualTo("HIGH");
    }
  }

  @Test
  void overTheUserLimitTheRulesAnswer() {
    String marker = marker();
    model.answer(
        marker,
        """
        {"notALabel":false,"prices":[{"amount":"4.79","type":"REGULAR"}],"multibuy":false}
        """);
    TestUser user = registerUser();

    for (int call = 0; call < 3; call++) {
      assertThat(post(READINGS, biscuitLabel(marker), user).string("interpreter")).isEqualTo("LLM");
    }
    assertThat(post(READINGS, biscuitLabel(marker), user).string("interpreter")).isEqualTo("RULES");
    assertThat(post(READINGS, biscuitLabel(marker), registerUser()).string("interpreter"))
        .as("another shopper has their own allowance")
        .isEqualTo("LLM");
  }

  private static String marker() {
    return "T" + System.nanoTime();
  }

  private static Map<String, Object> biscuitLabel(String marker) {
    Map<String, Object> body = new HashMap<>();
    body.put("kind", "SHELF_LABEL");
    body.put(
        "lines",
        List.of(
            line("BISC AMANT TRIPLO VITARELLA 200G", 8, 18),
            line("R$ 4,79", 40, 44),
            line("R$ 23,95/kg 7896213004576", 96, 14),
            line(marker, 120, 6)));
    return body;
  }

  private static Map<String, Object> line(String text, int top, int height) {
    return Map.of(
        "text", text, "box", Map.of("left", 10, "top", top, "width", 300, "height", height));
  }
}
