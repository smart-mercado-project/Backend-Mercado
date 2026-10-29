package com.mercado.backend.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.mercado.backend.capture.application.PriceType;
import com.mercado.backend.capture.application.PriceUnit;
import com.mercado.backend.capture.application.port.InterpretedLabel;
import com.mercado.backend.capture.application.port.InterpreterUnavailableException;
import com.mercado.backend.integration.llm.LabelJsonMapper;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class LabelJsonMapperTest {
  private final LabelJsonMapper mapper = new LabelJsonMapper(JsonMapper.builder().build());

  @Test
  void readsACompleteAnswer() {
    InterpretedLabel label =
        mapper.read(
            """
            {"notALabel":false,
             "prices":[{"amount":"15.90","type":"REGULAR"},{"amount":"13.9","type":"PROMOTIONAL"}],
             "unitPrice":{"amount":"27.80","unit":"KG"},
             "name":"Café Tradicional","brand":"Pilão",
             "packageQuantity":"500","packageUnit":"G","barcode":"789 6089 012019","multibuy":true}
            """);

    assertThat(label.prices())
        .containsExactly(
            new InterpretedLabel.Price(new BigDecimal("15.90"), PriceType.REGULAR),
            new InterpretedLabel.Price(new BigDecimal("13.90"), PriceType.PROMOTIONAL));
    assertThat(label.unitPrice())
        .isEqualTo(new InterpretedLabel.UnitPrice(new BigDecimal("27.80"), PriceUnit.KG));
    assertThat(label.name()).isEqualTo("Café Tradicional");
    assertThat(label.packageQuantity()).isEqualByComparingTo("500");
    assertThat(label.barcode()).isEqualTo("7896089012019");
    assertThat(label.multibuy()).isTrue();
  }

  @Test
  void toleratesMissingFieldsAndDropsAmountsWithMoreThanTwoDecimals() {
    InterpretedLabel label =
        mapper.read("{\"prices\":[{\"amount\":\"4.799\",\"type\":\"REGULAR\"}]}");

    assertThat(label.prices()).isEmpty();
    assertThat(label.notALabel()).isFalse();
    assertThat(label.name()).isNull();
    assertThat(label.unitPrice()).isNull();
  }

  @Test
  void rejectsAnswersThatAreNotTheExpectedJson() {
    for (String answer :
        new String[] {
          "Sorry, I cannot read this.",
          "[1, 2]",
          "{\"prices\":[{\"amount\":\"4.79\",\"type\":\"CHEAP\"}]}",
          "{\"prices\":\"4.79\"}",
          "{\"multibuy\":\"yes\"}"
        }) {
      assertThatThrownBy(() -> mapper.read(answer))
          .as(answer)
          .isInstanceOfSatisfying(
              InterpreterUnavailableException.class,
              failure ->
                  assertThat(failure.reason())
                      .isEqualTo(InterpreterUnavailableException.Reason.INVALID_OUTPUT));
    }
  }
}
