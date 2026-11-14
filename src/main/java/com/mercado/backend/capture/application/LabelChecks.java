package com.mercado.backend.capture.application;

import com.mercado.backend.capture.application.LabelReading.Check;
import com.mercado.backend.capture.application.LabelReading.Confidence;
import com.mercado.backend.capture.application.LabelReading.Interpreter;
import com.mercado.backend.capture.application.LabelReading.Warning;
import com.mercado.backend.catalog.application.SkuView;
import com.mercado.backend.measurement.application.MeasurementUnitCatalog;
import com.mercado.backend.measurement.application.Unit;
import com.mercado.backend.measurement.application.UnitConverter;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Turns a resolved reading into the client answer: selects the price, checks it against the printed
 * unit price and the scanned product, and grades confidence. The same checks apply to every
 * interpreter; a model never grades its own reading.
 */
public final class LabelChecks {
  private static final BigDecimal MIN_TOLERANCE = new BigDecimal("0.02");
  private static final BigDecimal RELATIVE_TOLERANCE = new BigDecimal("0.01");
  private static final double NAME_OVERLAP = 0.4;
  private static final Set<String> GENERIC_WORDS =
      Set.of(
          "DE",
          "DA",
          "DO",
          "DAS",
          "DOS",
          "COM",
          "SEM",
          "PARA",
          "TIPO",
          "PCT",
          "PACOTE",
          "UN",
          "UNIDADE",
          "TRADICIONAL",
          "ORIGINAL",
          "CAIXA",
          "LATA",
          "GARRAFA",
          "EMBALAGEM");

  private final MeasurementUnitCatalog units;
  private final AbbreviationDictionary abbreviations;

  public LabelChecks(MeasurementUnitCatalog units, AbbreviationDictionary abbreviations) {
    this.units = units;
    this.abbreviations = abbreviations;
  }

  public LabelReading assemble(
      LabelKind kind,
      ResolvedLabel label,
      SkuView sku,
      Interpreter interpreter,
      String interpreterVersion) {
    boolean shelf = kind == LabelKind.SHELF_LABEL;
    ResolvedLabel.Price selected = select(label);
    List<LabelReading.Price> prices = new ArrayList<>();
    for (ResolvedLabel.Price price : label.prices()) {
      prices.add(new LabelReading.Price(price.amount(), price.type(), price == selected));
    }

    Check consistency = shelf ? consistency(label, selected, sku) : Check.UNKNOWN;
    Check productMatch = shelf && sku != null ? productMatch(label, sku) : null;

    Set<Warning> warnings = EnumSet.noneOf(Warning.class);
    if (productMatch == Check.MISMATCH) warnings.add(Warning.PRODUCT_MISMATCH);
    if (consistency == Check.MISMATCH) warnings.add(Warning.PRICE_INCONSISTENT);
    if (label.prices().stream().anyMatch(price -> !price.inText())) {
      warnings.add(Warning.PRICE_NOT_IN_TEXT);
    }
    if (label.multibuy()) warnings.add(Warning.MULTIBUY_NOT_APPLIED);
    if (label.prices().stream().anyMatch(price -> price.type() == PriceType.MEMBER)) {
      warnings.add(Warning.MEMBER_PRICE_PRESENT);
    }

    return new LabelReading(
        kind,
        interpreter,
        interpreterVersion,
        confidence(kind, label, selected, consistency),
        List.copyOf(prices),
        label.unitPrice(),
        label.name(),
        shelf ? label.brand() : null,
        shelf ? label.packageQuantity() : null,
        shelf ? label.packageUnit() : null,
        shelf ? label.gtin() : null,
        consistency,
        productMatch,
        List.copyOf(warnings),
        null,
        null);
  }

  /** An offer price read in the text wins; otherwise the first regular price, unless ambiguous. */
  static ResolvedLabel.Price select(ResolvedLabel label) {
    Optional<ResolvedLabel.Price> offer =
        label.prices().stream()
            .filter(price -> price.inText() && price.type() == PriceType.PROMOTIONAL)
            .findFirst();
    if (offer.isPresent()) {
      return offer.get();
    }
    if (label.ambiguous()) {
      return null;
    }
    return label.prices().stream()
        .filter(price -> price.inText() && price.type() == PriceType.REGULAR)
        .findFirst()
        .orElse(null);
  }

  private static Confidence confidence(
      LabelKind kind, ResolvedLabel label, ResolvedLabel.Price selected, Check consistency) {
    if (label.prices().isEmpty()) {
      return Confidence.NONE;
    }
    if (selected == null || label.ambiguous() || consistency == Check.MISMATCH) {
      return Confidence.LOW;
    }
    boolean checked =
        kind == LabelKind.PRODUCE_SIGN
            ? label.unitPrice() != null && !label.unitAssumed()
            : consistency == Check.MATCHES;
    return checked && !label.inferredCents() && !label.unitAssumed()
        ? Confidence.HIGH
        : Confidence.MEDIUM;
  }

  /** The selected price divided by the package content must match the printed unit price. */
  private Check consistency(ResolvedLabel label, ResolvedLabel.Price selected, SkuView sku) {
    ResolvedLabel.UnitPrice unitPrice = label.unitPrice();
    BigDecimal quantity = sku != null ? sku.packageQuantity() : label.packageQuantity();
    String unitCode = sku != null ? sku.packageUnitCode() : label.packageUnit();
    if (selected == null || unitPrice == null || quantity == null || unitCode == null) {
      return Check.UNKNOWN;
    }
    Optional<Unit> content = units.findByCode(unitCode);
    Optional<Unit> basis = units.findByCode(unitPrice.unit().name());
    if (content.isEmpty() || basis.isEmpty() || !content.get().sameDimensionAs(basis.get())) {
      return Check.UNKNOWN;
    }
    BigDecimal inBasis = UnitConverter.convert(quantity, content.get(), basis.get());
    if (inBasis.signum() <= 0) {
      return Check.UNKNOWN;
    }
    BigDecimal expected = selected.amount().divide(inBasis, 4, RoundingMode.HALF_UP);
    BigDecimal tolerance = MIN_TOLERANCE.max(unitPrice.amount().multiply(RELATIVE_TOLERANCE));
    return expected.subtract(unitPrice.amount()).abs().compareTo(tolerance) <= 0
        ? Check.MATCHES
        : Check.MISMATCH;
  }

  /** Whether the label describes the scanned product: shared brand or enough shared name words. */
  private Check productMatch(ResolvedLabel label, SkuView sku) {
    if (label.name() == null && label.brand() == null) {
      return Check.UNKNOWN;
    }
    Set<String> read = words(label.name());
    read.addAll(words(label.brand()));
    if (sku.brand() != null) {
      Set<String> brand = words(sku.brand());
      if (!brand.isEmpty() && read.containsAll(brand)) {
        return Check.MATCHES;
      }
    }
    Set<String> catalog = words(sku.name());
    if (catalog.isEmpty() || read.isEmpty()) {
      return Check.UNKNOWN;
    }
    Set<String> shared = new HashSet<>(catalog);
    shared.retainAll(read);
    if (shared.isEmpty()) {
      return Check.MISMATCH;
    }
    return shared.size() >= NAME_OVERLAP * catalog.size() ? Check.MATCHES : Check.UNKNOWN;
  }

  private Set<String> words(String text) {
    Set<String> words = new HashSet<>();
    if (text == null) {
      return words;
    }
    for (String word : LabelText.fold(text).split("[^\\p{L}\\d]+")) {
      String expanded = abbreviations.expand(word).map(LabelText::fold).orElse(word);
      if (expanded.length() > 2
          && expanded.chars().noneMatch(Character::isDigit)
          && !GENERIC_WORDS.contains(expanded)) {
        words.add(expanded);
      }
    }
    return words;
  }
}
