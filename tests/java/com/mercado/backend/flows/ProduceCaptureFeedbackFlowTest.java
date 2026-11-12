package com.mercado.backend.flows;

import static org.assertj.core.api.Assertions.assertThat;

import com.mercado.backend.capture.model.CaptureEvent;
import com.mercado.backend.capture.repository.CaptureEventRepository;
import com.mercado.backend.support.IntegrationTestSupport;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

/** Produce recognized from a photo: the model's answer is stored apart from the cart line. */
class ProduceCaptureFeedbackFlowTest extends IntegrationTestSupport {
  @Autowired CaptureEventRepository events;

  @Test
  void aLineRecognizedFromAPhotoRecordsTheModelsAnswer() {
    TestUser user = registerUser();
    String items = itemsPath(startSession(user, null));
    String version = uniqueVersion();

    Json cart =
        post(items, camera("tomate-italiano", feedback(version, "tomate", "0.87316")), user);

    assertThat(cart.status()).isEqualTo(HttpStatus.CREATED);
    assertThat(cart.string("items.0.entryMethod")).isEqualTo("PRODUCE_CAMERA");
    assertThat(cart.string("items.0.produce.slug")).isEqualTo("tomate-italiano");
    List<CaptureEvent> recorded = recorded(version);
    assertThat(recorded).hasSize(1);
    CaptureEvent event = recorded.getFirst();
    assertThat(event.getSuggestedLabel()).isEqualTo("tomate");
    assertThat(event.getConfidence()).isEqualByComparingTo(new BigDecimal("0.8732"));
    assertThat(event.getChosenProduceItemId()).isNotNull();
    assertThat(event.getRecordedOn()).isNotNull();
  }

  @Test
  void aReplacementRecognizedFromAPhotoAlsoRecordsIt() {
    TestUser user = registerUser();
    String items = itemsPath(startSession(user, null));
    String source = post(items, item("Fruta", "1", "KG", "5.00"), user).string("items.0.id");
    String version = uniqueVersion();

    Json replaced =
        post(
            items + "/" + source + "/substitutions",
            Map.of("replacement", camera("manga", feedback(version, "other", "0.41"))),
            user);

    assertThat(replaced.status()).isEqualTo(HttpStatus.CREATED);
    assertThat(recorded(version))
        .singleElement()
        .extracting(CaptureEvent::getSuggestedLabel)
        .isEqualTo("other");
  }

  @Test
  void aRejectedSuggestionIsRecordedWithoutAChosenItem() {
    TestUser user = registerUser();
    String items = itemsPath(startSession(user, null));
    String version = uniqueVersion();
    Map<String, Object> renamed = camera("tomate", feedback(version, "tomate", "0.62"));
    renamed.remove("produceSlug");
    renamed.put("name", "Caqui");

    Json cart = post(items, renamed, user);

    assertThat(cart.status()).isEqualTo(HttpStatus.CREATED);
    assertThat(cart.string("items.0.name")).isEqualTo("Caqui");
    assertThat(cart.string("items.0.produce")).isNull();
    assertThat(recorded(version))
        .singleElement()
        .satisfies(
            event -> {
              assertThat(event.getSuggestedLabel()).isEqualTo("tomate");
              assertThat(event.getChosenProduceItemId()).isNull();
            });
  }

  @Test
  void feedbackNeedsTheCameraEntryMethod() {
    TestUser user = registerUser();
    String items = itemsPath(startSession(user, null));
    String version = uniqueVersion();
    Map<String, Object> fromList = camera("tomate", feedback(version, "tomate", "0.9"));
    fromList.put("entryMethod", "PRODUCE_LIST");
    Map<String, Object> typed = camera("tomate", feedback(version, "tomate", "0.9"));
    typed.remove("produceSlug");
    typed.put("name", "Tomate");
    typed.put("entryMethod", "MANUAL");

    Json listed = post(items, fromList, user);
    Json manual = post(items, typed, user);

    assertThat(listed.status()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(listed.code()).isEqualTo("INVALID_CART_ITEM");
    assertThat(manual.code()).isEqualTo("INVALID_CART_ITEM");
    assertThat(recorded(version)).isEmpty();
  }

  @Test
  void rejectsMalformedFeedback() {
    TestUser user = registerUser();
    String items = itemsPath(startSession(user, null));

    Json tooConfident =
        post(items, camera("tomate", feedback("produce-v1", "tomate", "1.2")), user);
    Json badLabel = post(items, camera("tomate", feedback("produce-v1", "Tomate!", "0.5")), user);

    assertThat(tooConfident.status()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(tooConfident.code()).isEqualTo("VALIDATION_FAILED");
    assertThat(badLabel.code()).isEqualTo("VALIDATION_FAILED");
  }

  @Test
  void aCameraLineWithoutFeedbackRecordsNothing() {
    TestUser user = registerUser();
    String items = itemsPath(startSession(user, null));
    long before = events.count();

    Json cart = post(items, camera("cebola", null), user);

    assertThat(cart.status()).isEqualTo(HttpStatus.CREATED);
    assertThat(cart.string("items.0.entryMethod")).isEqualTo("PRODUCE_CAMERA");
    assertThat(events.count()).isEqualTo(before);
  }

  private List<CaptureEvent> recorded(String version) {
    return events.findAll().stream().filter(e -> e.getModelVersion().equals(version)).toList();
  }

  private static String uniqueVersion() {
    return "test-" + UUID.randomUUID().toString().substring(0, 8);
  }

  private static String itemsPath(String sessionId) {
    return "/api/shopping-sessions/" + sessionId + "/cart-items";
  }

  private static Map<String, Object> feedback(String version, String label, String confidence) {
    return Map.of("modelVersion", version, "suggestedLabel", label, "confidence", confidence);
  }

  private static Map<String, Object> camera(String slug, Map<String, Object> feedback) {
    Map<String, Object> body = new HashMap<>();
    body.put("produceSlug", slug);
    body.put("quantity", "1");
    body.put("unit", "KG");
    body.put("priceAmount", "6.99");
    body.put("entryMethod", "PRODUCE_CAMERA");
    if (feedback != null) {
      body.put("captureFeedback", feedback);
    }
    return body;
  }
}
