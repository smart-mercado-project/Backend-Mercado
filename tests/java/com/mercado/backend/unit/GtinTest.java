package com.mercado.backend.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.mercado.backend.catalog.model.Gtin;
import com.mercado.backend.catalog.model.IdentifierType;
import com.mercado.backend.support.TestGtins;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class GtinTest {
  @Test
  void acceptsRealBrazilianEan13AndNormalizesToFourteenDigits() {
    Gtin gtin = Gtin.parse(" 7891000100103 ");

    assertThat(gtin.value()).isEqualTo("7891000100103");
    assertThat(gtin.normalized()).isEqualTo("07891000100103");
    assertThat(gtin.type()).isEqualTo(IdentifierType.GTIN_13);
  }

  @Test
  void acceptsEveryGtinLengthAndKeepsLeadingZeroes() {
    assertThat(Gtin.parse("96385074").type()).isEqualTo(IdentifierType.GTIN_8);
    assertThat(Gtin.parse("036000291452").normalized()).isEqualTo("00036000291452");
    Gtin gtin14 = Gtin.parse(TestGtins.withCheckDigit("1789100010010"));
    assertThat(gtin14.type()).isEqualTo(IdentifierType.GTIN_14);
    assertThat(gtin14.normalized()).isEqualTo(gtin14.value());
  }

  @Test
  void sameProductInDifferentLengthsIsEqual() {
    assertThat(Gtin.parse("036000291452")).isEqualTo(Gtin.parse("0036000291452"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"7891000100104", "78910001001", "789100010010x", "", "   "})
  void rejectsInvalidCodes(String code) {
    assertThatThrownBy(() -> Gtin.parse(code)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void rejectsStoreAndVariableWeightCodes() {
    // EAN-13 prefix 2 (scale labels), GS1 prefix 02 (UPC-A number system 2), prefix 04 (in-store).
    for (String body : new String[] {"200123456789", "020123456789", "041234567890"}) {
      String code = TestGtins.withCheckDigit(body);
      assertThatThrownBy(() -> Gtin.parse(code))
          .as(code)
          .isInstanceOf(IllegalArgumentException.class)
          .hasMessageContaining("Store-internal");
    }
    assertThatThrownBy(() -> Gtin.parse(TestGtins.withCheckDigit("2123456")))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void rejectsNull() {
    assertThatThrownBy(() -> Gtin.parse(null)).isInstanceOf(IllegalArgumentException.class);
  }
}
