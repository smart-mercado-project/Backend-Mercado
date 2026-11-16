package com.mercado.backend.unit;

import static com.mercado.backend.unit.Labels.ABBREVIATIONS;
import static com.mercado.backend.unit.Labels.BRANDS;
import static com.mercado.backend.unit.Labels.line;
import static org.assertj.core.api.Assertions.assertThat;

import com.mercado.backend.capture.application.LabelKind;
import com.mercado.backend.capture.application.LabelKindClassifier;
import com.mercado.backend.capture.application.LabelText;
import com.mercado.backend.capture.application.ProduceItemView;
import com.mercado.backend.capture.application.ProduceMatcher;
import com.mercado.backend.capture.application.RawLine;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Matching sign names to the produce list, and telling signs from shelf labels. */
class ProduceMatchingTest {
  static final List<ProduceItemView> ITEMS =
      List.of(
          item("tomate", "Tomate", "tomate", "KG"),
          item("tomate-italiano", "Tomate italiano", "tomate", "KG"),
          item("tomate-cereja", "Tomate-cereja", "tomate-cereja", "KG", "tomate cereja"),
          item("mandioca", "Mandioca", "mandioca", "KG", "macaxeira", "aipim"),
          item("banana", "Banana", "banana", "KG"),
          item("banana-prata", "Banana prata", "banana", "KG"),
          item("limao", "Limão", "limao", "KG"),
          item("limao-tahiti", "Limão tahiti", "limao", "KG", "limao taiti"),
          item("alface", "Alface", "alface", "UNIT"),
          item("alface-crespa", "Alface crespa", "alface", "UNIT"));
  static final ProduceMatcher MATCHER = new ProduceMatcher(ITEMS, ABBREVIATIONS);

  @ParameterizedTest
  @CsvSource({
    "'TOMATE ITALIANO', tomate-italiano",
    "'Tomate', tomate",
    "'TOMATE CEREJA', tomate-cereja",
    "'Tomate-cereja', tomate-cereja",
    "'MACAXEIRA', mandioca",
    "'AIPIM DESCASCADO', mandioca",
    "'BANANA PRATA KG', banana-prata",
    "'BANANAS', banana",
    "'LIMÕES TAITI', limao-tahiti",
    "'TOM ITALIANO', tomate-italiano",
    "'ALFACE CRESPA HIDROPONICA', alface-crespa"
  })
  void matchesNamesSynonymsPluralsAndAbbreviations(String text, String slug) {
    assertThat(MATCHER.match(text)).map(ProduceItemView::slug).contains(slug);
  }

  @Test
  void returnsNothingForTextThatNamesNoListedItem() {
    assertThat(MATCHER.match("BISCOITO AMANTEIGADO")).isEmpty();
    assertThat(MATCHER.match(null)).isEmpty();
    assertThat(MATCHER.match("  ")).isEmpty();
  }

  @Test
  void tellsShelfLabelsFromProduceSigns() {
    assertThat(
            kind(
                line("BISC AMANT TRIPLO VITARELLA 200G", 8, 18),
                line("R$ 4,79", 40, 44),
                line("R$ 23,95/KG 7896213004576", 96, 14)))
        .isEqualTo(LabelKind.SHELF_LABEL);
    assertThat(kind(line("CAFE PILAO 500G", 0, 18), line("R$ 13,90", 30, 44)))
        .isEqualTo(LabelKind.SHELF_LABEL);
    assertThat(kind(line("TOMATE ITALIANO R$ 7,49 KG", 0, 30))).isEqualTo(LabelKind.PRODUCE_SIGN);
    assertThat(kind(line("BANANA PRATA", 0, 20), line("5,99", 30, 50), line("KG", 85, 14)))
        .isEqualTo(LabelKind.PRODUCE_SIGN);
    assertThat(kind(line("R$ 4,99 O KG", 0, 30))).isEqualTo(LabelKind.PRODUCE_SIGN);
    assertThat(kind(line("R$ 9,99", 0, 30))).as("no signals").isEqualTo(LabelKind.SHELF_LABEL);
  }

  private static LabelKind kind(RawLine... lines) {
    return LabelKindClassifier.classify(LabelText.normalize(List.of(lines)), BRANDS, MATCHER);
  }

  private static ProduceItemView item(
      String slug, String name, String species, String unit, String... aliases) {
    return new ProduceItemView(
        UUID.randomUUID(), slug, name, species, List.of(aliases), null, unit);
  }

  @Test
  void aVarietyWinsOverItsSpecies() {
    Optional<ProduceItemView> match = MATCHER.match("BANANA PRATA");
    assertThat(match).map(ProduceItemView::species).contains("banana");
    assertThat(match).map(ProduceItemView::slug).contains("banana-prata");
  }
}
