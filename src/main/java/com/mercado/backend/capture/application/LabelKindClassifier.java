package com.mercado.backend.capture.application;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Tells a shelf label from a produce sign when the client cannot (one "photograph" button). Shelf
 * labels print a barcode, a brand or the package contents, and usually both a price and a price per
 * kilogram; produce signs name an item of the produce list and price it per kilogram or unit.
 * Without signals either way, a shelf label is assumed.
 */
public final class LabelKindClassifier {
  private static final Pattern CONTENT =
      Pattern.compile("(?<![\\d/,.])\\d+(?:[.,]\\d+)?\\s?(?:KG|GR|G|ML|LT|L)\\b");

  private LabelKindClassifier() {}

  public static LabelKind classify(List<TextLine> lines, Brands brands, ProduceMatcher produce) {
    LabelCandidates asShelf = LabelCandidates.from(lines, LabelKind.SHELF_LABEL);
    LabelCandidates asSign = LabelCandidates.from(lines, LabelKind.PRODUCE_SIGN);
    int shelf = 0;
    int sign = 0;

    if (asShelf.gtin().isPresent()) shelf += 3;
    List<TextLine> wordLines =
        lines.stream()
            .filter(line -> asSign.money().stream().noneMatch(money -> money.line() == line))
            .toList();
    if (wordLines.stream().anyMatch(line -> CONTENT.matcher(line.text()).find())) shelf += 2;
    if (wordLines.stream()
        .anyMatch(line -> brands.longestMatch(List.of(line.text().split(" "))).isPresent())) {
      shelf += 2;
    }
    boolean unitPrice = asShelf.money().stream().anyMatch(MoneyCandidate::isUnitPrice);
    boolean productPrice = asShelf.money().stream().anyMatch(money -> !money.isUnitPrice());
    if (unitPrice && productPrice) shelf += 1;

    if (lines.stream().anyMatch(line -> produce.match(line.text()).isPresent())) sign += 3;
    Optional<MoneyCandidate> main =
        asSign.money().stream()
            .filter(money -> !money.member())
            .max(Comparator.comparingDouble(MoneyCandidate::relHeight));
    if (main.isPresent() && main.get().isUnitPrice()) sign += 2;

    return sign > shelf ? LabelKind.PRODUCE_SIGN : LabelKind.SHELF_LABEL;
  }
}
