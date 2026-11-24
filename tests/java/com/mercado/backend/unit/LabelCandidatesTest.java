package com.mercado.backend.unit;

import static com.mercado.backend.unit.Labels.candidates;
import static com.mercado.backend.unit.Labels.line;
import static com.mercado.backend.unit.Labels.money;
import static org.assertj.core.api.Assertions.assertThat;

import com.mercado.backend.capture.application.LabelCandidates;
import com.mercado.backend.capture.application.LabelKind;
import com.mercado.backend.capture.application.MoneyCandidate;
import com.mercado.backend.capture.application.MoneyCandidate.OfferRole;
import com.mercado.backend.capture.application.PriceUnit;
import java.util.List;
import org.junit.jupiter.api.Test;

class LabelCandidatesTest {
  private static final LabelKind SHELF = LabelKind.SHELF_LABEL;

  @Test
  void readsAmountsWithAndWithoutTheCurrencySign() {
    List<MoneyCandidate> money =
        candidates(SHELF, line("R$ 13,90", 0, 40), line("12.49", 50, 20), line("R$13.90", 80, 20))
            .money();

    assertThat(money)
        .extracting(MoneyCandidate::amount)
        .containsExactly(money("13.90"), money("12.49"), money("13.90"));
    assertThat(money).extracting(MoneyCandidate::currencySymbol).containsExactly(true, false, true);
  }

  @Test
  void aCurrencySignMisreadByOcrStillMarksTheAmount() {
    List<MoneyCandidate> money =
        candidates(
                SHELF,
                line("Varejo", 0, 14),
                line("RS12.49", 20, 44),
                line("Atacado", 70, 14),
                line("AS9.99", 90, 30))
            .money();

    assertThat(money)
        .extracting(MoneyCandidate::amount)
        .containsExactly(money("12.49"), money("9.99"));
    assertThat(money).extracting(MoneyCandidate::currencySymbol).containsExactly(true, true);
  }

  @Test
  void aUnitMarkerAloneOnTheNextLineIsNotAUnitPrice() {
    List<MoneyCandidate> money =
        candidates(SHELF, line("R$1,39", 0, 92), line("UNID", 51, 19)).money();

    assertThat(money).singleElement().extracting(MoneyCandidate::unit).isNull();
  }

  @Test
  void ignoresContentDatesCodesAndAmountsOutOfRange() {
    LabelCandidates read =
        candidates(
            SHELF,
            line("QUEIJO 1,50 KG", 0, 20),
            line("IMPRESSO 25/10/26", 30, 10),
            line("R$ 12.345,00", 50, 20),
            line("7896213004576", 80, 10));

    assertThat(read.money()).isEmpty();
  }

  @Test
  void readsPrintedUnitPricesAndTheirBasis() {
    List<MoneyCandidate> money =
        candidates(
                SHELF,
                line("R$ 27,80/KG", 0, 14),
                line("R$ 8,90 O LITRO", 20, 14),
                line("R$ 2,10 POR UNIDADE", 40, 14),
                line("R$ 0,99 100G", 60, 14),
                line("PRECO POR KG R$ 31,20", 80, 14))
            .money();

    assertThat(money)
        .extracting(MoneyCandidate::unit)
        .containsExactly(PriceUnit.KG, PriceUnit.L, PriceUnit.UNIT, PriceUnit.KG, PriceUnit.KG);
    assertThat(money.get(3).per100()).isTrue();
    assertThat(money.get(3).unitAmount()).isEqualByComparingTo("9.90");
  }

  @Test
  void aUnitMarkerBelongsOnlyToTheAmountRightBeforeIt() {
    List<MoneyCandidate> money = candidates(SHELF, line("R$ 13,90 R$ 27,80/KG", 0, 20)).money();

    assertThat(money)
        .extracting(MoneyCandidate::amount)
        .containsExactly(money("13.90"), money("27.80"));
    assertThat(money.get(0).unit()).isNull();
    assertThat(money.get(1).unit()).isEqualTo(PriceUnit.KG);
  }

  @Test
  void aShortLineBelowCanCarryTheUnit() {
    List<MoneyCandidate> money =
        candidates(LabelKind.PRODUCE_SIGN, line("5,99", 0, 40), line("KG", 45, 12)).money();

    assertThat(money).singleElement().extracting(MoneyCandidate::unit).isEqualTo(PriceUnit.KG);
  }

  @Test
  void marksOfferRolesLoyaltyPricesAndMultibuy() {
    LabelCandidates read =
        candidates(
            SHELF,
            line("DE R$ 15,90 POR R$ 13,90", 0, 30),
            line("CLUBE R$ 12,49", 40, 20),
            line("LEVE 3 PAGUE 2", 70, 14));

    assertThat(read.money())
        .extracting(MoneyCandidate::role)
        .containsExactly(OfferRole.FROM, OfferRole.TO, OfferRole.NONE);
    assertThat(read.money()).extracting(MoneyCandidate::member).containsExactly(false, false, true);
    assertThat(read.multibuy()).isTrue();
  }

  @Test
  void joinsCentsPrintedApart() {
    MoneyCandidate spaced = candidates(SHELF, line("R$ 4 79", 0, 40)).money().getFirst();
    MoneyCandidate raised =
        candidates(SHELF, line("4", 100, 10, 40, 60), line("79", 145, 12, 30, 24))
            .money()
            .getFirst();
    MoneyCandidate bare =
        candidates(SHELF, line("479", 0, 60), line("NOME", 70, 10)).money().getFirst();

    assertThat(spaced.amount()).isEqualByComparingTo("4.79");
    assertThat(spaced.superscript()).isTrue();
    assertThat(raised.amount()).isEqualByComparingTo("4.79");
    assertThat(raised.superscript()).isTrue();
    assertThat(bare.amount()).isEqualByComparingTo("4.79");
    assertThat(bare.inferredCents()).isTrue();
  }

  @Test
  void keepsTheOnlyValidPrintedGtin() {
    assertThat(candidates(SHELF, line("7896089012019", 0, 10), line("13,90", 20, 30)).gtin())
        .hasValueSatisfying(gtin -> assertThat(gtin.value()).isEqualTo("7896089012019"));
    assertThat(candidates(SHELF, line("7896089012018", 0, 10)).gtin())
        .as("invalid check digit")
        .isEmpty();
    assertThat(candidates(SHELF, line("7896089012019 7896213004576", 0, 10)).gtin())
        .as("two different codes")
        .isEmpty();
    assertThat(candidates(LabelKind.PRODUCE_SIGN, line("7896089012019", 0, 10)).gtin()).isEmpty();
  }
}
