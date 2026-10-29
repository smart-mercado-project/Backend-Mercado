package com.mercado.backend.unit;

import static com.mercado.backend.unit.Labels.ABBREVIATIONS;
import static com.mercado.backend.unit.Labels.BRANDS;
import static com.mercado.backend.unit.Labels.candidates;
import static com.mercado.backend.unit.Labels.line;
import static com.mercado.backend.unit.Labels.money;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.mercado.backend.capture.application.LabelCandidates;
import com.mercado.backend.capture.application.LabelKind;
import com.mercado.backend.capture.application.ModelReadingValidator;
import com.mercado.backend.capture.application.PriceType;
import com.mercado.backend.capture.application.PriceUnit;
import com.mercado.backend.capture.application.RawLine;
import com.mercado.backend.capture.application.ResolvedLabel;
import com.mercado.backend.capture.application.RuleBasedLabelInterpreter;
import com.mercado.backend.capture.application.port.InterpretedLabel;
import com.mercado.backend.capture.application.port.InterpreterUnavailableException;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class ModelReadingValidatorTest {
  private final ModelReadingValidator validator = new ModelReadingValidator();

  @Test
  void keepsPricesTheTextShows() {
    ResolvedLabel label =
        validate(
            model(List.of(price("4.79", PriceType.REGULAR)), null),
            line("BISCOITO", 0, 18),
            line("R$ 4,79", 30, 44));

    assertThat(label.prices())
        .containsExactly(new ResolvedLabel.Price(money("4.79"), PriceType.REGULAR, true));
  }

  @Test
  void aPriceAbsentFromTheTextIsKeptButMarked() {
    ModelReadingValidator.Validation validation =
        validation(model(List.of(price("4.99", PriceType.REGULAR)), null), line("BISCOITO", 0, 18));

    assertThat(validation.label().prices())
        .containsExactly(new ResolvedLabel.Price(money("4.99"), PriceType.REGULAR, false));
    assertThat(validation.rejected()).containsExactly("price_not_in_text");
  }

  @Test
  void findsAmountsTheRulesDidNotParse() {
    ResolvedLabel spaced =
        validate(
            model(List.of(price("13.90", PriceType.REGULAR)), null), line("CAFE 13 90 UN", 0, 20));
    ResolvedLabel split =
        validate(
            model(List.of(price("4.79", PriceType.REGULAR)), null),
            line("PRECO 4", 0, 40),
            line("79 CADA", 50, 14));
    ResolvedLabel inside =
        validate(
            model(List.of(price("13.90", PriceType.REGULAR)), null), line("COD 113901", 0, 20));

    assertThat(spaced.prices().getFirst().inText()).isTrue();
    assertThat(split.prices().getFirst().inText()).isTrue();
    assertThat(inside.prices().getFirst().inText()).as("digits inside a longer number").isFalse();
  }

  @Test
  void aValueThePrintShowsAsAUnitPriceIsNotAProductPrice() {
    ModelReadingValidator.Validation validation =
        validation(
            model(
                List.of(price("13.90", PriceType.REGULAR), price("27.80", PriceType.REGULAR)),
                null),
            line("R$ 13,90", 0, 44),
            line("R$ 27,80/KG", 50, 14));

    assertThat(validation.label().prices())
        .extracting(ResolvedLabel.Price::amount)
        .containsExactly(money("13.90"));
    assertThat(validation.label().unitPrice())
        .isEqualTo(new ResolvedLabel.UnitPrice(money("27.80"), PriceUnit.KG));
    assertThat(validation.rejected()).contains("price_is_unit");
  }

  @Test
  void theSameValueAsPriceAndAsUnitPriceIsAccepted() {
    ResolvedLabel label =
        validate(
            model(List.of(price("19.90", PriceType.REGULAR)), null),
            line("QUEIJO 1KG", 0, 18),
            line("R$ 19,90", 30, 44),
            line("R$ 19,90/KG", 80, 14));

    assertThat(label.prices()).extracting(ResolvedLabel.Price::inText).containsExactly(true);
  }

  @Test
  void aLoyaltyPriceCalledRegularStaysALoyaltyPrice() {
    ResolvedLabel label =
        validate(
            model(
                List.of(price("13.90", PriceType.REGULAR), price("12.49", PriceType.REGULAR)),
                null),
            line("R$ 13,90", 0, 44),
            line("CLUBE R$ 12,49", 50, 20));

    assertThat(label.prices())
        .extracting(ResolvedLabel.Price::type)
        .containsExactly(PriceType.REGULAR, PriceType.MEMBER);
  }

  @Test
  void ordersOffersFirstAndRegularPricesByPrintSize() {
    ResolvedLabel label =
        validate(
            model(
                List.of(
                    price("2.10", PriceType.REGULAR),
                    price("12.49", PriceType.MEMBER),
                    price("13.90", PriceType.PROMOTIONAL),
                    price("15.90", PriceType.REGULAR)),
                null),
            line("DE R$ 15,90", 0, 30),
            line("POR R$ 13,90", 40, 44),
            line("CLUBE R$ 12,49", 90, 20),
            line("R$ 2,10", 120, 8));

    assertThat(label.prices())
        .extracting(ResolvedLabel.Price::amount)
        .containsExactly(money("13.90"), money("15.90"), money("2.10"), money("12.49"));
  }

  @Test
  void fallsBackToTheRulesWhenNoModelPriceIsInTheText() {
    ResolvedLabel label =
        validate(
            model(List.of(price("9.99", PriceType.REGULAR)), null),
            line("BISCOITO", 0, 18),
            line("R$ 4,79", 30, 44));

    assertThat(label.prices())
        .containsExactly(
            new ResolvedLabel.Price(money("4.79"), PriceType.REGULAR, true),
            new ResolvedLabel.Price(money("9.99"), PriceType.REGULAR, false));
  }

  @Test
  void acceptsAUnitPriceConvertedFrom100Grams() {
    ResolvedLabel label =
        validate(
            model(
                List.of(price("4.99", PriceType.REGULAR)),
                new InterpretedLabel.UnitPrice(money("9.90"), PriceUnit.KG)),
            line("R$ 4,99", 0, 44),
            line("R$ 0,99 100G", 50, 14));

    assertThat(label.unitPrice())
        .isEqualTo(new ResolvedLabel.UnitPrice(money("9.90"), PriceUnit.KG));
  }

  @Test
  void keepsOnlyAValidPrintedBarcodeAndValidContents() {
    InterpretedLabel invalid =
        new InterpretedLabel(
            false,
            List.of(price("4.79", PriceType.REGULAR)),
            null,
            "Biscoito",
            "Vitarella",
            new BigDecimal("-1"),
            "G",
            "7896089012018",
            false);
    InterpretedLabel unprinted =
        new InterpretedLabel(
            false,
            List.of(price("4.79", PriceType.REGULAR)),
            null,
            "Biscoito",
            null,
            new BigDecimal("200"),
            "G",
            "7896089012019",
            false);

    ModelReadingValidator.Validation rejected = validation(invalid, line("R$ 4,79", 0, 44));
    ModelReadingValidator.Validation accepted = validation(unprinted, line("R$ 4,79", 0, 44));

    assertThat(rejected.label().gtin()).isNull();
    assertThat(rejected.label().packageQuantity()).isNull();
    assertThat(rejected.rejected()).contains("barcode", "content");
    assertThat(accepted.label().gtin()).as("valid but not printed").isNull();
    assertThat(accepted.label().packageQuantity()).isEqualByComparingTo("200");
  }

  @Test
  void notALabelIsTrustedOnlyWithoutPricesInTheText() {
    InterpretedLabel notALabel =
        new InterpretedLabel(true, List.of(), null, null, null, null, null, null, false);

    assertThat(validate(notALabel, line("CARRINHO", 0, 18)).prices()).isEmpty();
    assertThatThrownBy(() -> validate(notALabel, line("R$ 4,79", 0, 44)))
        .isInstanceOf(InterpreterUnavailableException.class);
  }

  private ResolvedLabel validate(InterpretedLabel model, RawLine... lines) {
    return validation(model, lines).label();
  }

  private ModelReadingValidator.Validation validation(InterpretedLabel model, RawLine... lines) {
    LabelCandidates candidates = candidates(LabelKind.SHELF_LABEL, lines);
    ResolvedLabel rules =
        new RuleBasedLabelInterpreter(ABBREVIATIONS, BRANDS)
            .interpret(LabelKind.SHELF_LABEL, candidates);
    return validator.validate(LabelKind.SHELF_LABEL, model, candidates, rules);
  }

  private static InterpretedLabel model(
      List<InterpretedLabel.Price> prices, InterpretedLabel.UnitPrice unitPrice) {
    return new InterpretedLabel(false, prices, unitPrice, null, null, null, null, null, false);
  }

  private static InterpretedLabel.Price price(String amount, PriceType type) {
    return new InterpretedLabel.Price(money(amount), type);
  }
}
