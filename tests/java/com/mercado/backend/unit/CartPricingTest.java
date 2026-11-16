package com.mercado.backend.unit;

import static org.assertj.core.api.Assertions.assertThat;

import com.mercado.backend.measurement.application.Unit;
import com.mercado.backend.shopping.application.CartPricing;
import com.mercado.backend.shopping.application.CartSummaryView;
import com.mercado.backend.shopping.model.CartItemDetails;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Numbers from the Container-1 and Container-3 screens and the domain documentation. */
class CartPricingTest {
  private final CartPricing pricing = new CartPricing(Units.CATALOG);

  @Test
  void packagedItemTotalAndPricePerKilogram() {
    CartItemDetails coffee = packaged("13.90", "4", "500", Units.G);

    assertThat(pricing.lineTotal(coffee)).isEqualByComparingTo("55.60");
    CartPricing.ComparablePrice perKg = pricing.comparablePrice(coffee).orElseThrow();
    assertThat(perKg.amount()).isEqualByComparingTo("27.80");
    assertThat(perKg.unitCode()).isEqualTo("KG");
  }

  @Test
  void looseItemSoldByWeight() {
    CartItemDetails tomatoes = line("7.50", "1.2", Units.KG, Units.KG);

    assertThat(pricing.lineTotal(tomatoes)).isEqualByComparingTo("9.00");
    assertThat(pricing.comparablePrice(tomatoes).orElseThrow().amount())
        .isEqualByComparingTo("7.50");
  }

  @Test
  void quantityIsConvertedToThePriceUnit() {
    CartItemDetails cheese = line("27.80", "500", Units.G, Units.KG);

    assertThat(pricing.lineTotal(cheese)).isEqualByComparingTo("13.90");
  }

  @Test
  void eachLineIsRoundedHalfUpBeforeSumming() {
    assertThat(pricing.lineTotal(line("10.00", "0.3335", Units.KG, Units.KG)))
        .isEqualByComparingTo("3.34");
    assertThat(pricing.lineTotal(line("10.00", "0.3334", Units.KG, Units.KG)))
        .isEqualByComparingTo("3.33");

    CartSummaryView summary =
        pricing.summarize(null, List.of(new BigDecimal("3.34"), new BigDecimal("3.33")));
    assertThat(summary.totalAmount()).isEqualByComparingTo("6.67");
  }

  @Test
  void summaryMatchesTheCurrentPurchaseScreen() {
    CartSummaryView summary =
        pricing.summarize(
            new BigDecimal("200.50"), List.of(new BigDecimal("55.60"), new BigDecimal("55.60")));

    assertThat(summary.itemCount()).isEqualTo(2);
    assertThat(summary.totalAmount()).isEqualByComparingTo("111.20");
    assertThat(summary.remainingAmount()).isEqualByComparingTo("89.30");
    assertThat(summary.budgetUsedPercent()).isEqualTo(55);
    assertThat(summary.overBudget()).isFalse();
  }

  @Test
  void budgetMayBeExceededOrAbsent() {
    CartSummaryView over =
        pricing.summarize(new BigDecimal("50.00"), List.of(new BigDecimal("55.60")));
    assertThat(over.remainingAmount()).isEqualByComparingTo("-5.60");
    assertThat(over.budgetUsedPercent()).isEqualTo(111);
    assertThat(over.overBudget()).isTrue();

    CartSummaryView none = pricing.summarize(null, List.of(new BigDecimal("55.60")));
    assertThat(none.remainingAmount()).isNull();
    assertThat(none.budgetUsedPercent()).isNull();
    assertThat(none.overBudget()).isFalse();

    CartSummaryView zero =
        pricing.summarize(BigDecimal.ZERO.setScale(2), List.of(new BigDecimal("1.00")));
    assertThat(zero.budgetUsedPercent()).isNull();
    assertThat(zero.overBudget()).isTrue();
  }

  @Test
  void countedContentIsComparedPerUnit() {
    CartPricing.ComparablePrice perEgg =
        pricing.comparablePrice(packaged("14.40", "1", "12", Units.UNIT)).orElseThrow();
    assertThat(perEgg.amount()).isEqualByComparingTo("1.20");
    assertThat(perEgg.unitCode()).isEqualTo("UNIT");
  }

  @Test
  void anItemPricedEachIsComparedPerUnit() {
    CartPricing.ComparablePrice perMango =
        pricing.comparablePrice(line("4.99", "2", Units.UNIT, Units.UNIT)).orElseThrow();
    assertThat(perMango.amount()).isEqualByComparingTo("4.99");
    assertThat(perMango.unitCode()).isEqualTo("UNIT");
  }

  @Test
  void contentsComeBeforeACountPriceUnit() {
    // Bought "each", but each is a 500 g bag: the kilo is what compares.
    CartItemDetails bag =
        new CartItemDetails(
            null,
            "Item",
            null,
            null,
            new BigDecimal("500"),
            Units.G.id(),
            BigDecimal.ONE,
            Units.UNIT.id(),
            new BigDecimal("4.50"),
            Units.UNIT.id());

    CartPricing.ComparablePrice perKg = pricing.comparablePrice(bag).orElseThrow();
    assertThat(perKg.amount()).isEqualByComparingTo("9.00");
    assertThat(perKg.unitCode()).isEqualTo("KG");
  }

  @Test
  void lengthIsComparedPerMetre() {
    CartPricing.ComparablePrice perMetre =
        pricing.comparablePrice(packaged("18.90", "1", "120", Units.M)).orElseThrow();
    assertThat(perMetre.amount()).isEqualByComparingTo("0.16");
    assertThat(perMetre.unitCode()).isEqualTo("M");

    CartPricing.ComparablePrice fromCentimetres =
        pricing.comparablePrice(packaged("18.90", "1", "12000", Units.CM)).orElseThrow();
    assertThat(fromCentimetres.amount()).isEqualByComparingTo("0.16");
    assertThat(fromCentimetres.unitCode()).isEqualTo("M");
  }

  @Test
  void washesAreComparedPerWash() {
    CartPricing.ComparablePrice perWash =
        pricing.comparablePrice(packaged("26.90", "1", "40", Units.WASH)).orElseThrow();
    assertThat(perWash.amount()).isEqualByComparingTo("0.67");
    assertThat(perWash.unitCode()).isEqualTo("WASH");
  }

  @Test
  void packagesAndServingsDoNotSayWhatIsInside() {
    assertThat(pricing.comparablePrice(line("4.99", "2", Units.PACKAGE, Units.PACKAGE))).isEmpty();
    assertThat(pricing.comparablePrice(packaged("8.00", "1", "4", Units.SERVING))).isEmpty();
  }

  @Test
  void volumeContentIsComparedPerLitre() {
    CartPricing.ComparablePrice perLitre =
        pricing.comparablePrice(packaged("9.98", "1", "2000", Units.ML)).orElseThrow();
    assertThat(perLitre.amount()).isEqualByComparingTo("4.99");
    assertThat(perLitre.unitCode()).isEqualTo("L");
  }

  private static CartItemDetails line(String price, String quantity, Unit unit, Unit priceUnit) {
    return new CartItemDetails(
        null,
        "Item",
        null,
        null,
        null,
        null,
        new BigDecimal(quantity),
        unit.id(),
        new BigDecimal(price),
        priceUnit.id());
  }

  private static CartItemDetails packaged(
      String price, String packages, String content, Unit contentUnit) {
    return new CartItemDetails(
        null,
        "Item",
        null,
        null,
        new BigDecimal(content),
        contentUnit.id(),
        new BigDecimal(packages),
        Units.PACKAGE.id(),
        new BigDecimal(price),
        Units.PACKAGE.id());
  }
}
