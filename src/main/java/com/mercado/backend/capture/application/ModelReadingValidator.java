package com.mercado.backend.capture.application;

import com.mercado.backend.capture.application.port.InterpretedLabel;
import com.mercado.backend.capture.application.port.InterpreterUnavailableException;
import com.mercado.backend.catalog.model.Gtin;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Checks a model's reading against the OCR text. The model is trusted for wording and layout, the
 * text for numbers: a price absent from the text is never preselected, a value the text prints as a
 * unit price is not a product price, and a barcode must be valid and printed. Rejected fields fall
 * back to what the rules read.
 */
public final class ModelReadingValidator {
  private static final Pattern DIGITS = Pattern.compile("\\d+");
  private static final Set<String> CONTENT_UNITS = Set.of("G", "KG", "ML", "L", "UNIT");
  private static final BigDecimal MAX_CONTENT = new BigDecimal("999999");

  /** The validated reading and the fields that were rejected, for metrics. */
  public record Validation(ResolvedLabel label, List<String> rejected) {}

  private record Evidence(List<MoneyCandidate> candidates) {
    boolean onlyUnitPrices() {
      return !candidates.isEmpty() && candidates.stream().allMatch(MoneyCandidate::isUnitPrice);
    }

    boolean onlyMemberPrices() {
      return !candidates.isEmpty() && candidates.stream().allMatch(MoneyCandidate::member);
    }

    double height() {
      return candidates.stream().mapToDouble(MoneyCandidate::relHeight).max().orElse(0);
    }

    boolean inferredCents() {
      return candidates.stream().anyMatch(MoneyCandidate::inferredCents);
    }
  }

  private record Accepted(ResolvedLabel.Price price, Evidence evidence) {}

  public Validation validate(
      LabelKind kind, InterpretedLabel model, LabelCandidates candidates, ResolvedLabel rules) {
    if (model.notALabel()) {
      if (!candidates.money().isEmpty()) {
        throw new InterpreterUnavailableException(
            InterpreterUnavailableException.Reason.INVALID_OUTPUT,
            "The model rejected a label whose text holds prices");
      }
      return new Validation(ResolvedLabel.empty(null, candidates.multibuy()), List.of());
    }
    List<String> rejected = new ArrayList<>();
    boolean shelf = kind == LabelKind.SHELF_LABEL;

    List<Accepted> inText = new ArrayList<>();
    List<ResolvedLabel.Price> notInText = new ArrayList<>();
    ResolvedLabel.UnitPrice movedUnitPrice = null;
    for (InterpretedLabel.Price price :
        model.prices() == null ? List.<InterpretedLabel.Price>of() : model.prices()) {
      if (price == null
          || price.amount() == null
          || price.type() == null
          || !inRange(price.amount())) {
        rejected.add("price");
        continue;
      }
      if (contains(inText, notInText, price)) {
        continue;
      }
      Optional<Evidence> evidence = evidence(price.amount(), candidates);
      if (evidence.isEmpty()) {
        rejected.add("price_not_in_text");
        notInText.add(new ResolvedLabel.Price(price.amount(), price.type(), false));
      } else if (shelf && evidence.get().onlyUnitPrices()) {
        rejected.add("price_is_unit");
        MoneyCandidate printed = evidence.get().candidates().getFirst();
        if (movedUnitPrice == null) {
          movedUnitPrice = new ResolvedLabel.UnitPrice(printed.unitAmount(), printed.unit());
        }
      } else {
        PriceType type = price.type();
        if (shelf && type != PriceType.MEMBER && evidence.get().onlyMemberPrices()) {
          rejected.add("price_is_member");
          type = PriceType.MEMBER; // a loyalty price is never selected, whatever the model says
        }
        inText.add(
            new Accepted(new ResolvedLabel.Price(price.amount(), type, true), evidence.get()));
      }
    }

    List<ResolvedLabel.Price> prices = new ArrayList<>();
    boolean inferredCents;
    if (inText.isEmpty()) {
      prices.addAll(rules.prices());
      inferredCents = rules.inferredCents();
    } else {
      inText.sort(
          Comparator.comparingInt((Accepted a) -> order(a.price().type()))
              .thenComparing(
                  Comparator.comparingDouble((Accepted a) -> a.evidence().height()).reversed()));
      inText.forEach(accepted -> prices.add(accepted.price()));
      inferredCents =
          inText.stream()
              .filter(a -> a.price().type() != PriceType.MEMBER)
              .findFirst()
              .map(a -> a.evidence().inferredCents())
              .orElse(false);
    }
    for (ResolvedLabel.Price price : notInText) {
      if (prices.stream().noneMatch(p -> p.amount().compareTo(price.amount()) == 0)) {
        prices.add(price);
      }
    }

    ResolvedLabel.UnitPrice unitPrice = unitPrice(model, candidates, rejected);
    if (unitPrice == null) {
      unitPrice = movedUnitPrice != null ? movedUnitPrice : rules.unitPrice();
    }
    boolean unitAssumed = !shelf && unitPrice == rules.unitPrice() && rules.unitAssumed();
    if (!shelf && unitPrice == null && !prices.isEmpty()) {
      unitPrice = new ResolvedLabel.UnitPrice(prices.getFirst().amount(), PriceUnit.KG);
      unitAssumed = true;
    }

    String name = text(model.name(), 2, 200);
    if (model.name() != null && name == null) rejected.add("name");
    String brand = shelf ? text(model.brand(), 1, 120) : null;
    BigDecimal quantity = null;
    String unit = null;
    if (shelf && model.packageQuantity() != null) {
      if (model.packageQuantity().signum() > 0
          && model.packageQuantity().compareTo(MAX_CONTENT) <= 0
          && CONTENT_UNITS.contains(model.packageUnit())) {
        quantity = model.packageQuantity();
        unit = model.packageUnit();
      } else {
        rejected.add("content");
      }
    }
    String gtin = shelf ? barcode(model.barcode(), candidates, rejected) : null;

    return new Validation(
        new ResolvedLabel(
            List.copyOf(prices),
            unitPrice,
            name != null ? name : rules.name(),
            shelf ? (brand != null ? brand : rules.brand()) : null,
            quantity != null ? quantity : (shelf ? rules.packageQuantity() : null),
            quantity != null ? unit : (shelf ? rules.packageUnit() : null),
            gtin != null ? gtin : rules.gtin(),
            model.multibuy() || rules.multibuy(),
            inText.isEmpty() && rules.ambiguous(),
            inferredCents,
            unitAssumed),
        List.copyOf(rejected));
  }

  private static int order(PriceType type) {
    return switch (type) {
      case PROMOTIONAL -> 0;
      case REGULAR -> 1;
      case MEMBER -> 2;
    };
  }

  private static boolean contains(
      List<Accepted> inText, List<ResolvedLabel.Price> notInText, InterpretedLabel.Price price) {
    return inText.stream().anyMatch(a -> same(a.price(), price))
        || notInText.stream().anyMatch(p -> same(p, price));
  }

  private static boolean same(ResolvedLabel.Price known, InterpretedLabel.Price price) {
    return known.type() == price.type() && known.amount().compareTo(price.amount()) == 0;
  }

  private static ResolvedLabel.UnitPrice unitPrice(
      InterpretedLabel model, LabelCandidates candidates, List<String> rejected) {
    InterpretedLabel.UnitPrice printed = model.unitPrice();
    if (printed == null || printed.amount() == null || printed.unit() == null) {
      return null;
    }
    BigDecimal per100 = printed.amount().divide(BigDecimal.TEN, 2, RoundingMode.HALF_UP);
    if (inRange(printed.amount())
        && (evidence(printed.amount(), candidates).isPresent()
            || evidence(per100, candidates).isPresent())) {
      return new ResolvedLabel.UnitPrice(printed.amount(), printed.unit());
    }
    rejected.add("unit_price");
    return null;
  }

  private static String barcode(String digits, LabelCandidates candidates, List<String> rejected) {
    if (digits == null || digits.isBlank()) {
      return null;
    }
    try {
      Gtin gtin = Gtin.parse(digits);
      boolean printed = candidates.lines().stream().anyMatch(l -> l.text().contains(gtin.value()));
      if (printed) {
        return gtin.value();
      }
    } catch (IllegalArgumentException invalid) {
      // falls through to the rejection
    }
    rejected.add("barcode");
    return null;
  }

  /**
   * Finds the amount in the text: as a money candidate, or as its digits spread over one to three
   * digit groups of a line ({@code 13,90}, {@code 13 90}) or split across neighboring lines (cents
   * printed apart). Digit groups keep {@code 1390} from matching inside {@code 11390}.
   */
  static Optional<Evidence> evidence(BigDecimal amount, LabelCandidates candidates) {
    List<MoneyCandidate> matches = candidates.withAmount(amount);
    if (!matches.isEmpty()) {
      return Optional.of(new Evidence(matches));
    }
    String digits = amount.setScale(2, RoundingMode.UNNECESSARY).toPlainString().replace(".", "");
    List<TextLine> lines = candidates.lines();
    for (TextLine line : lines) {
      List<String> groups = groups(line.text());
      for (int start = 0; start < groups.size(); start++) {
        StringBuilder joined = new StringBuilder();
        for (int size = 0; size < 3 && start + size < groups.size(); size++) {
          joined.append(groups.get(start + size));
          if (joined.toString().equals(digits)) {
            return Optional.of(new Evidence(List.of()));
          }
        }
      }
      if (!groups.isEmpty() && line.index() + 1 < lines.size()) {
        List<String> next = groups(lines.get(line.index() + 1).text());
        if (!next.isEmpty() && (groups.getLast() + next.getFirst()).equals(digits)) {
          return Optional.of(new Evidence(List.of()));
        }
      }
    }
    return Optional.empty();
  }

  private static List<String> groups(String text) {
    List<String> groups = new ArrayList<>();
    Matcher matcher = DIGITS.matcher(text);
    while (matcher.find()) {
      groups.add(matcher.group());
    }
    return groups;
  }

  private static boolean inRange(BigDecimal amount) {
    return amount.signum() > 0
        && amount.scale() <= 2
        && amount.compareTo(LabelCandidates.MAX_AMOUNT) <= 0;
  }

  private static String text(String value, int min, int max) {
    if (value == null) {
      return null;
    }
    String stripped = value.strip();
    return stripped.length() < min || stripped.length() > max || stripped.contains("\n")
        ? null
        : stripped;
  }
}
