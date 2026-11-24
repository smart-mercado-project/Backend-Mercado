package com.mercado.backend.unit;

import static com.mercado.backend.unit.Labels.line;
import static org.assertj.core.api.Assertions.assertThat;

import com.mercado.backend.capture.application.LabelText;
import com.mercado.backend.capture.application.TextLine;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class LabelTextTest {
  @ParameterizedTest
  @CsvSource({
    "'R$ 1O,9O', 'R$ 10,90'",
    "'R$4,7O', 'R$4,70'",
    "'5OOG', '500G'",
    "'27,8O/KG', '27,80/KG'",
    "'BIS LACTA 126G', 'BIS LACTA 126G'",
    "'SKOL350ML', 'SKOL350ML'",
    "'LEITE 1L', 'LEITE 1L'",
    "'OI BOLO', 'OI BOLO'",
    "'Café  Pilão   Trad.', 'CAFE PILAO TRAD.'"
  })
  void foldsTextAndFixesDigitsOnlyInsideNumbers(String ocr, String expected) {
    assertThat(LabelText.normalize(List.of(line(ocr, 0, 10))).getFirst().text())
        .isEqualTo(expected);
  }

  @ParameterizedTest
  @CsvSource({
    "'RS12.49', 'R$12.49'",
    "'RS 12,49', 'R$ 12,49'",
    "'AS9.99', 'R$9.99'",
    "'R5 1.249,90', 'R$ 1.249,90'",
    "'RS', 'RS'",
    "'ARROZ RS', 'ARROZ RS'",
    "'PARS 12,49', 'PARS 12,49'"
  })
  void readsAMisreadCurrencySignOnlyBeforeAnAmount(String ocr, String expected) {
    assertThat(LabelText.normalize(List.of(line(ocr, 0, 10))).getFirst().text())
        .isEqualTo(expected);
  }

  @Test
  void keepsTheOriginalSpellingForDisplay() {
    TextLine line = LabelText.normalize(List.of(line("Café  Pilão", 0, 10))).getFirst();

    assertThat(line.raw()).isEqualTo("Café Pilão");
    assertThat(line.text()).isEqualTo("CAFE PILAO");
  }

  @Test
  void ordersLinesTopToBottomAndLeftToRightWithinABand() {
    List<TextLine> lines =
        LabelText.normalize(
            List.of(
                line("BAIXO", 10, 100, 100, 20),
                line("DIREITA", 200, 12, 100, 20),
                line("ESQUERDA", 10, 10, 100, 20)));

    assertThat(lines).extracting(TextLine::text).containsExactly("ESQUERDA", "DIREITA", "BAIXO");
    assertThat(lines).extracting(TextLine::index).containsExactly(0, 1, 2);
  }

  @Test
  void measuresPrintSizeAgainstTheTallestLine() {
    List<TextLine> lines = LabelText.normalize(List.of(line("NOME", 0, 11), line("4,79", 20, 44)));

    assertThat(lines).extracting(TextLine::relHeight).containsExactly(0.25, 1.0);
  }
}
