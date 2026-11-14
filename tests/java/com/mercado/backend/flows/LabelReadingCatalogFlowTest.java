package com.mercado.backend.flows;

import static org.assertj.core.api.Assertions.assertThat;

import com.mercado.backend.support.FakeCatalogTestSupport;
import com.mercado.backend.support.FakeProductCatalogProvider;
import com.mercado.backend.support.TestGtins;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestPropertySource;

/** A label reading names the catalog product its code points to, in the same request. */
@TestPropertySource(properties = "app.capture.catalog-lookup-timeout=400ms")
class LabelReadingCatalogFlowTest extends FakeCatalogTestSupport {
  private static final String READINGS = "/api/capture/label-readings";

  @Test
  void theCodeReadInThePhotoNamesTheProduct() {
    TestUser user = registerUser();
    String barcode = coffee();
    Map<String, Object> body = label(TestGtins.next());
    body.put("printedBarcode", barcode);

    Json reading = post(READINGS, body, user);

    assertThat(reading.status()).isEqualTo(HttpStatus.OK);
    assertThat(reading.string("catalogProduct.barcode")).isEqualTo(barcode);
    assertThat(reading.string("catalogProduct.source")).isEqualTo("PRINTED_CODE");
    assertThat(reading.string("catalogProduct.sku.name")).isEqualTo("Café Tradicional");
    assertThat(reading.string("catalogProduct.sku.id"))
        .isEqualTo(get("/api/catalog/lookup?barcode=" + barcode, user).string("sku.id"));
    // Without a scanned product, the label is checked against the one its code names.
    assertThat(reading.string("productMatch")).isEqualTo("MATCHES");
    assertThat(reading.string("priceConsistency")).isEqualTo("MATCHES");
  }

  @Test
  void aLabelWithoutAPrintedCodeIsNotCheckedAgainstTheGtinInItsText() {
    Json reading = post(READINGS, label(coffee()), registerUser());

    assertThat(reading.string("catalogProduct.source")).isEqualTo("LABEL_TEXT");
    assertThat(reading.body()).doesNotContainKey("productMatch");
  }

  @Test
  void withoutAPrintedCodeTheGtinInTheTextNamesTheProduct() {
    String barcode = coffee();

    Json reading = post(READINGS, label(barcode), registerUser());

    assertThat(reading.string("gtin")).isEqualTo(barcode);
    assertThat(reading.string("catalogProduct.source")).isEqualTo("LABEL_TEXT");
    assertThat(reading.string("catalogProduct.sku.name")).isEqualTo("Café Tradicional");
  }

  @Test
  void aPrintedCodeThatIsNotAGtinIsIgnored() {
    String barcode = coffee();
    Map<String, Object> body = label(barcode);
    body.put("printedBarcode", wrongCheckDigit(barcode));

    Json reading = post(READINGS, body, registerUser());

    assertThat(reading.status()).isEqualTo(HttpStatus.OK);
    assertThat(reading.string("catalogProduct.source")).isEqualTo("LABEL_TEXT");
  }

  @Test
  void theLabelOfAScannedProductDoesNotLookUpTheGtinInItsText() {
    TestUser user = registerUser();
    String scanned = coffee();
    String skuId = get("/api/catalog/lookup?barcode=" + scanned, user).string("sku.id");
    String inText = coffee();
    Map<String, Object> body = label(inText);
    body.put("context", Map.of("skuId", skuId));

    Json reading = post(READINGS, body, user);

    assertThat(reading.string("productMatch")).isNotNull();
    assertThat(reading.body()).doesNotContainKey("catalogProduct");
    assertThat(catalog.calls(inText)).isZero();
  }

  @Test
  void anUnknownCodeNamesNoProduct() {
    String unknown = TestGtins.next();
    Map<String, Object> body = label(TestGtins.next());
    body.put("printedBarcode", unknown);

    Json reading = post(READINGS, body, registerUser());

    assertThat(reading.status()).isEqualTo(HttpStatus.OK);
    assertThat(reading.body()).doesNotContainKey("catalogProduct");
    assertThat(catalog.calls(unknown)).isEqualTo(1);
  }

  @Test
  void aSlowLookupDoesNotHoldTheReadingAndFinishesInTheBackground() throws InterruptedException {
    TestUser user = registerUser();
    String barcode = coffee();
    catalog.givenDelay(barcode, Duration.ofMillis(1_500));
    Map<String, Object> body = label(TestGtins.next());
    body.put("printedBarcode", barcode);

    long started = System.nanoTime();
    Json reading = post(READINGS, body, user);
    long elapsedMs = (System.nanoTime() - started) / 1_000_000;

    assertThat(reading.status()).isEqualTo(HttpStatus.OK);
    assertThat(reading.body()).doesNotContainKey("catalogProduct");
    assertThat(elapsedMs).isLessThan(1_500);

    // The lookup kept going and stored the product, so the next scan finds it locally.
    Thread.sleep(1_800);
    assertThat(get("/api/catalog/lookup?barcode=" + barcode, user).at("found")).isEqualTo(true);
    assertThat(catalog.calls(barcode)).isEqualTo(1);
  }

  @Test
  void requiresAuthentication() {
    assertThat(post(READINGS, label(TestGtins.next()), null).status())
        .isEqualTo(HttpStatus.UNAUTHORIZED);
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

  /** A shelf label whose text prints the given GTIN. */
  private static Map<String, Object> label(String gtin) {
    Map<String, Object> body = new HashMap<>();
    body.put("kind", "SHELF_LABEL");
    body.put(
        "lines",
        List.of(
            line("CAFE TRADICIONAL PILAO 500G", 8, 18),
            line("R$ 13,90", 40, 44),
            line("R$ 27,80/kg " + gtin, 96, 14)));
    return body;
  }

  private static Map<String, Object> line(String text, int top, int height) {
    return Map.of(
        "text", text, "box", Map.of("left", 10, "top", top, "width", 300, "height", height));
  }

  private static String wrongCheckDigit(String barcode) {
    char last = barcode.charAt(barcode.length() - 1);
    return barcode.substring(0, barcode.length() - 1) + (last == '9' ? '0' : (char) (last + 1));
  }
}
