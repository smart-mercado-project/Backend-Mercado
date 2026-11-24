package com.mercado.backend.unit;

import static com.mercado.backend.unit.Labels.line;
import static com.mercado.backend.unit.Labels.read;
import static com.mercado.backend.unit.Labels.shelf;
import static com.mercado.backend.unit.Labels.sign;
import static com.mercado.backend.unit.Labels.sku;
import static org.assertj.core.api.Assertions.assertThat;

import com.mercado.backend.capture.application.LabelKind;
import com.mercado.backend.capture.application.LabelReading;
import com.mercado.backend.capture.application.LabelReading.Check;
import com.mercado.backend.capture.application.LabelReading.Confidence;
import com.mercado.backend.capture.application.LabelReading.Warning;
import com.mercado.backend.capture.application.PriceType;
import com.mercado.backend.capture.application.PriceUnit;
import java.math.BigDecimal;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The mandatory examples of the label-reading spec, read by the rules and graded by the checks. */
class RuleBasedLabelReadingTest {
  @Test
  void regularPriceMatchingTheCatalogContents() {
    LabelReading reading =
        read(
            LabelKind.SHELF_LABEL,
            sku("Café Torrado e Moído Tradicional", "Pilão", "500", "G"),
            line("CAFE PILAO TRAD 500G", 8, 18),
            line("R$ 13,90", 40, 44),
            line("R$ 27,80/KG", 96, 14));

    assertThat(selected(reading)).isEqualByComparingTo("13.90");
    assertThat(reading.unitPrice().amount()).isEqualByComparingTo("27.80");
    assertThat(reading.unitPrice().unit()).isEqualTo(PriceUnit.KG);
    assertThat(reading.priceConsistency()).isEqualTo(Check.MATCHES);
    assertThat(reading.productMatch()).isEqualTo(Check.MATCHES);
    assertThat(reading.confidence()).isEqualTo(Confidence.HIGH);
    assertThat(reading.warnings()).isEmpty();
  }

  @Test
  void anOfferSelectsTheLowerPrice() {
    LabelReading reading = shelf(line("DE R$ 15,90 POR R$ 13,90", 0, 30));

    assertThat(reading.prices())
        .extracting(LabelReading.Price::type, LabelReading.Price::selected)
        .containsExactlyInAnyOrder(
            org.assertj.core.groups.Tuple.tuple(PriceType.PROMOTIONAL, true),
            org.assertj.core.groups.Tuple.tuple(PriceType.REGULAR, false));
    assertThat(selected(reading)).isEqualByComparingTo("13.90");
  }

  @Test
  void anOfferSplitAcrossLinesStillSelectsTheOfferPrice() {
    LabelReading reading =
        shelf(
            line("CAFE PILAO TRAD 500G", 5, 16),
            line("DE R$ 15,90 POR", 30, 20),
            line("R$ 13,90", 55, 44),
            line("CLUBE R$ 12,49", 105, 18));

    assertThat(selected(reading)).isEqualByComparingTo("13.90");
    assertThat(reading.prices())
        .extracting(LabelReading.Price::amount)
        .containsExactly(new BigDecimal("13.90"), new BigDecimal("12.49"), new BigDecimal("15.90"));
  }

  @Test
  void aNameEndingInDeDoesNotMakeAnOffer() {
    LabelReading reading = shelf(line("DOCE DE", 0, 18), line("R$ 8,90", 30, 44));

    assertThat(selected(reading)).isEqualByComparingTo("8.90");
  }

  @Test
  void aLoyaltyPriceIsShownButNeverSelected() {
    LabelReading reading = shelf(line("R$ 13,90", 0, 44), line("CLUBE R$ 12,49", 50, 20));

    assertThat(selected(reading)).isEqualByComparingTo("13.90");
    assertThat(reading.prices())
        .anySatisfy(
            price -> {
              assertThat(price.type()).isEqualTo(PriceType.MEMBER);
              assertThat(price.amount()).isEqualByComparingTo("12.49");
              assertThat(price.selected()).isFalse();
            });
    assertThat(reading.warnings()).containsExactly(Warning.MEMBER_PRICE_PRESENT);
  }

  @Test
  void aUnitPriceThatContradictsTheContentsLowersConfidence() {
    LabelReading reading =
        read(
            LabelKind.SHELF_LABEL,
            sku("Biscoito Recheado", "Marca", "300", "G"),
            line("R$ 4,99", 0, 44),
            line("R$ 0,99 100G", 50, 14));

    assertThat(reading.unitPrice().amount()).isEqualByComparingTo("9.90");
    assertThat(reading.priceConsistency()).isEqualTo(Check.MISMATCH);
    assertThat(reading.warnings()).contains(Warning.PRICE_INCONSISTENT);
    assertThat(reading.confidence()).isEqualTo(Confidence.LOW);
  }

  @Test
  void multibuyOffersAreFlaggedNotApplied() {
    LabelReading reading = shelf(line("LEVE 3 PAGUE 2", 0, 16), line("R$ 5,49", 30, 44));

    assertThat(selected(reading)).isEqualByComparingTo("5.49");
    assertThat(reading.warnings()).containsExactly(Warning.MULTIBUY_NOT_APPLIED);
  }

  @Test
  void aPrintedCodeIsReturnedAndNotReadAsMoney() {
    LabelReading reading = shelf(line("7896089012019", 0, 12), line("13,90", 30, 44));

    assertThat(reading.gtin()).isEqualTo("7896089012019");
    assertThat(reading.prices()).singleElement();
    assertThat(selected(reading)).isEqualByComparingTo("13.90");
  }

  @Test
  void readsNameBrandAndContentsOfAnUnknownProduct() {
    LabelReading reading =
        shelf(
            line("BISC AMANT TRIPLO VITARELLA 200G", 8, 18),
            line("R$ 4,79", 40, 44),
            line("R$ 23,95/KG 7896213004576", 96, 14));

    assertThat(reading.name()).isEqualTo("Biscoito Amanteigado Triplo");
    assertThat(reading.brand()).isEqualTo("Vitarella");
    assertThat(reading.packageQuantity()).isEqualByComparingTo("200");
    assertThat(reading.packageUnit()).isEqualTo("G");
    assertThat(reading.priceConsistency()).isEqualTo(Check.MATCHES);
    assertThat(reading.gtin()).isEqualTo("7896213004576");
    assertThat(reading.confidence()).isEqualTo(Confidence.HIGH);
  }

  @Test
  void centsPrintedApartFormOnePrice() {
    LabelReading reading = shelf(line("4", 100, 10, 40, 60), line("79", 145, 12, 30, 24));

    assertThat(selected(reading)).isEqualByComparingTo("4.79");
  }

  @Test
  void aLabelOfAnotherProductIsFlagged() {
    LabelReading reading =
        read(
            LabelKind.SHELF_LABEL,
            sku("Café Torrado e Moído Tradicional", "Pilão", "500", "G"),
            line("ACUCAR REFINADO UNIAO 1KG", 0, 18),
            line("R$ 4,59", 30, 44));

    assertThat(reading.productMatch()).isEqualTo(Check.MISMATCH);
    assertThat(reading.warnings()).contains(Warning.PRODUCT_MISMATCH);
  }

  @Test
  void aCurrencySignMisreadAsRsStillReadsThePrices() {
    LabelReading reading =
        shelf(
            line("ARROZ TIPO1 CAMIL 5KG FD6", 8, 18),
            line("30/09/2015", 30, 12),
            line("Varejo", 45, 14),
            line("RS 12,49", 62, 44),
            line("Atacado", 110, 14),
            line("RS 9.99", 128, 30),
            line("UN", 162, 10),
            line("RS", 174, 10),
            line("FD", 186, 10),
            line("LEVE + PA", 198, 12),
            line("17896006711251", 214, 12));

    assertThat(selected(reading)).isEqualByComparingTo("12.49");
    assertThat(reading.prices())
        .extracting(LabelReading.Price::amount)
        .anyMatch(amount -> amount.compareTo(new BigDecimal("9.99")) == 0);
  }

  @Test
  void aUnitMarkerUnderThePriceKeepsItThePrice() {
    LabelReading reading =
        shelf(
            line("ÁGUA MINERAL SEM GÁS 500ML", 203, 66),
            line("R$1,39", 295, 92),
            line("R$ 2,78 por LITRO", 397, 45),
            line("UNID", 346, 19),
            line("07896371000038", 358, 20));

    assertThat(selected(reading)).isEqualByComparingTo("1.39");
    assertThat(reading.unitPrice().amount()).isEqualByComparingTo("2.78");
    assertThat(reading.unitPrice().unit()).isEqualTo(PriceUnit.L);
    assertThat(reading.name()).isEqualTo("Água Mineral sem Gás");
    assertThat(reading.confidence()).isEqualTo(Confidence.HIGH);
  }

  @Test
  void twoSimilarPricesLeaveTheChoiceToTheShopper() {
    LabelReading reading = shelf(line("R$ 13,90", 0, 40), line("R$ 15,90", 50, 38));

    assertThat(reading.prices()).hasSize(2).noneMatch(LabelReading.Price::selected);
    assertThat(reading.confidence()).isEqualTo(Confidence.LOW);
  }

  @Test
  void aUnitPriceOnTheSameLineDoesNotTurnThePriceIntoAUnitPrice() {
    LabelReading reading = shelf(line("CAFE 500G", 0, 18), line("R$ 13,90 R$ 27,80/KG", 30, 40));

    assertThat(selected(reading)).isEqualByComparingTo("13.90");
    assertThat(reading.unitPrice().amount()).isEqualByComparingTo("27.80");
    assertThat(reading.priceConsistency()).isEqualTo(Check.MATCHES);
  }

  @Test
  void readsMultipackContents() {
    LabelReading reading = shelf(line("REFRIG GUARANA 12X350ML", 0, 18), line("R$ 32,90", 30, 44));

    assertThat(reading.name()).isEqualTo("Refrigerante Guarana");
    assertThat(reading.packageQuantity()).isEqualByComparingTo("4200");
    assertThat(reading.packageUnit()).isEqualTo("ML");
  }

  @Test
  void nothingReadableGivesNoConfidence() {
    LabelReading reading = shelf(line("OFERTA", 0, 30));

    assertThat(reading.prices()).isEmpty();
    assertThat(reading.confidence()).isEqualTo(Confidence.NONE);
  }

  @Test
  void signWithNameAndPriceOnOneLine() {
    LabelReading reading = sign(line("TOMATE ITALIANO R$ 7,49 KG", 0, 30));

    assertThat(reading.name()).isEqualTo("Tomate Italiano");
    assertThat(selected(reading)).isEqualByComparingTo("7.49");
    assertThat(reading.unitPrice().unit()).isEqualTo(PriceUnit.KG);
    assertThat(reading.confidence()).isEqualTo(Confidence.HIGH);
  }

  @Test
  void signPricedPerUnit() {
    LabelReading reading = sign(line("ALFACE CRESPA R$ 3,49 UN", 0, 30));

    assertThat(reading.name()).isEqualTo("Alface Crespa");
    assertThat(reading.unitPrice().unit()).isEqualTo(PriceUnit.UNIT);
  }

  @Test
  void signSpreadOverSeparateLines() {
    LabelReading reading =
        sign(line("BANANA PRATA", 0, 20), line("5,99", 30, 50), line("KG", 85, 14));

    assertThat(reading.name()).isEqualTo("Banana Prata");
    assertThat(selected(reading)).isEqualByComparingTo("5.99");
    assertThat(reading.unitPrice().unit()).isEqualTo(PriceUnit.KG);
    assertThat(reading.confidence()).isEqualTo(Confidence.HIGH);
  }

  @Test
  void signWithoutNameOrUnit() {
    LabelReading named = sign(line("R$ 4,99 O KG", 0, 30));
    LabelReading bare = sign(line("R$ 4,99", 0, 30));

    assertThat(named.name()).isNull();
    assertThat(named.unitPrice().unit()).isEqualTo(PriceUnit.KG);
    assertThat(bare.unitPrice().unit()).isEqualTo(PriceUnit.KG);
    assertThat(bare.confidence()).isEqualTo(Confidence.MEDIUM);
  }

  private static BigDecimal selected(LabelReading reading) {
    Optional<LabelReading.Price> price =
        reading.prices().stream().filter(LabelReading.Price::selected).findFirst();
    assertThat(price).as("a selected price").isPresent();
    return price.get().amount();
  }
}
