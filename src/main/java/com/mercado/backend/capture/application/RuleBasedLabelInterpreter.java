package com.mercado.backend.capture.application;

import com.mercado.backend.capture.application.MoneyCandidate.OfferRole;
import com.mercado.backend.catalog.model.Gtin;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic label reading: the largest price is the product price, a "de X por Y" offer selects
 * Y, loyalty prices are never selected, and the first text line above the price names the product.
 * It is the fallback of the model interpreter and the default when no model is configured.
 */
public final class RuleBasedLabelInterpreter {
  public static final String VERSION = "rules-1";

  /** A second price this tall relative to the first leaves no rule to choose between them. */
  static final double AMBIGUOUS_HEIGHT = 0.77;

  private static final Locale PT_BR = Locale.forLanguageTag("pt-BR");
  private static final Pattern CONTENT =
      Pattern.compile("^(\\d+(?:[.,]\\d+)?)(KG|GR|G|ML|LT|L|UND|UN)$");
  private static final Pattern MULTIPACK =
      Pattern.compile("^(\\d+)X(\\d+(?:[.,]\\d+)?)(KG|GR|G|ML|LT|L)$");
  private static final Pattern NUMBER = Pattern.compile("^\\d+(?:[.,]\\d+)?$");
  private static final Pattern UNIT_WORD = Pattern.compile("^(KG|GR|G|ML|LT|L|UND|UN)$");
  private static final Pattern MULTIPLIER = Pattern.compile("^(\\d+)X$");
  private static final Pattern NOISE =
      Pattern.compile("^(?:R\\$|\\$|\\d{5,}|[\\d.,/]+|[^\\p{L}\\d]+)$");
  private static final Set<String> CONNECTORS =
      Set.of("DE", "DA", "DO", "DAS", "DOS", "E", "COM", "SEM", "PARA", "EM");
  private static final Set<String> LABEL_WORDS =
      Set.of(
          "R$",
          "PRECO",
          "OFERTA",
          "PROMOCAO",
          "POR",
          "DE",
          "KG",
          "UN",
          "UND",
          "CADA",
          "LEVE",
          "PAGUE",
          "CLUBE",
          "CARTAO",
          "APP",
          "LITRO",
          "O",
          "A",
          "NORMAL",
          "ATE",
          "VALIDADE");

  private final AbbreviationDictionary abbreviations;
  private final Brands brands;

  public RuleBasedLabelInterpreter(AbbreviationDictionary abbreviations, Brands brands) {
    this.abbreviations = abbreviations;
    this.brands = brands;
  }

  public ResolvedLabel interpret(LabelKind kind, LabelCandidates candidates) {
    String gtin = candidates.gtin().map(Gtin::value).orElse(null);
    return kind == LabelKind.PRODUCE_SIGN ? sign(candidates) : shelfLabel(candidates, gtin);
  }

  private ResolvedLabel shelfLabel(LabelCandidates candidates, String gtin) {
    List<MoneyCandidate> money = candidates.money();
    List<ResolvedLabel.Price> prices = new ArrayList<>();
    money.stream()
        .filter(c -> !c.isUnitPrice() && c.role() == OfferRole.TO)
        .forEach(c -> add(prices, c.amount(), PriceType.PROMOTIONAL));
    money.stream()
        .filter(c -> !c.isUnitPrice() && c.member() && c.role() == OfferRole.NONE)
        .forEach(c -> add(prices, c.amount(), PriceType.MEMBER));
    List<MoneyCandidate> regular =
        money.stream()
            .filter(c -> !c.isUnitPrice() && !c.member() && c.role() == OfferRole.NONE)
            .sorted(Comparator.comparingDouble(MoneyCandidate::relHeight).reversed())
            .toList();
    regular.forEach(c -> add(prices, c.amount(), PriceType.REGULAR));
    // The "de" price of an offer is regular but never preferred over another regular price.
    money.stream()
        .filter(c -> !c.isUnitPrice() && c.role() == OfferRole.FROM)
        .forEach(c -> add(prices, c.amount(), PriceType.REGULAR));

    boolean promotion = prices.stream().anyMatch(p -> p.type() == PriceType.PROMOTIONAL);
    boolean ambiguous =
        !promotion
            && regular.size() >= 2
            && regular.get(1).relHeight() >= AMBIGUOUS_HEIGHT * regular.get(0).relHeight()
            && regular.get(1).amount().compareTo(regular.get(0).amount()) != 0;
    MoneyCandidate main =
        money.stream()
            .filter(c -> !c.isUnitPrice() && c.role() == OfferRole.TO)
            .findFirst()
            .orElse(regular.isEmpty() ? null : regular.getFirst());
    ResolvedLabel.UnitPrice unitPrice =
        money.stream()
            .filter(MoneyCandidate::isUnitPrice)
            .max(Comparator.comparingDouble(MoneyCandidate::relHeight))
            .map(c -> new ResolvedLabel.UnitPrice(c.unitAmount(), c.unit()))
            .orElse(null);
    ProductText product = productText(candidates, main == null ? null : main.line());
    return new ResolvedLabel(
        List.copyOf(prices),
        unitPrice,
        product.name(),
        product.brand(),
        product.quantity(),
        product.unit(),
        gtin,
        candidates.multibuy(),
        ambiguous,
        main != null && main.inferredCents(),
        false);
  }

  private ResolvedLabel sign(LabelCandidates candidates) {
    Optional<MoneyCandidate> main =
        candidates.money().stream()
            .filter(c -> !c.member())
            .max(Comparator.comparingDouble(MoneyCandidate::relHeight));
    if (main.isEmpty()) {
      return ResolvedLabel.empty(null, candidates.multibuy());
    }
    MoneyCandidate price = main.get();
    boolean assumed = !price.isUnitPrice();
    BigDecimal amount = price.unitAmount();
    return new ResolvedLabel(
        List.of(new ResolvedLabel.Price(amount, PriceType.REGULAR, true)),
        new ResolvedLabel.UnitPrice(amount, assumed ? PriceUnit.KG : price.unit()),
        signName(candidates, price),
        null,
        null,
        null,
        null,
        candidates.multibuy(),
        false,
        price.inferredCents(),
        assumed);
  }

  private static void add(List<ResolvedLabel.Price> prices, BigDecimal amount, PriceType type) {
    boolean known = prices.stream().anyMatch(p -> p.amount().compareTo(amount) == 0);
    if (!known) {
      prices.add(new ResolvedLabel.Price(amount, type, true));
    }
  }

  // --- product text ---------------------------------------------------------------------------

  private record ProductText(String name, String brand, BigDecimal quantity, String unit) {
    static final ProductText NONE = new ProductText(null, null, null, null);
  }

  private record Word(String raw, String folded) {}

  private ProductText productText(LabelCandidates candidates, TextLine priceLine) {
    List<TextLine> names =
        candidates.lines().stream().filter(line -> isNameLine(candidates, line)).toList();
    if (names.isEmpty()) {
      return ProductText.NONE;
    }
    TextLine first =
        names.stream()
            .filter(line -> priceLine == null || line.centerY() < priceLine.centerY())
            .findFirst()
            .orElse(names.getFirst());
    List<Word> words = new ArrayList<>(words(first));
    TextLine next =
        first.index() + 1 < candidates.lines().size()
            ? candidates.lines().get(first.index() + 1)
            : null;
    if (next != null
        && names.contains(next)
        && next != priceLine
        && Math.abs(next.height() - first.height()) <= 0.15 * first.height()
        && (priceLine == null || next.centerY() < priceLine.centerY())) {
      words.addAll(words(next));
    }

    BigDecimal quantity = null;
    String unit = null;
    int contentStart = -1;
    int contentEnd = -1;
    for (int i = 0; i < words.size(); i++) {
      String word = words.get(i).folded();
      Matcher multipack = MULTIPACK.matcher(word);
      Matcher single = CONTENT.matcher(word);
      if (multipack.matches()) {
        quantity = decimal(multipack.group(1)).multiply(decimal(multipack.group(2)));
        unit = unitCode(multipack.group(3));
        contentStart = i;
        contentEnd = i + 1;
      } else if (single.matches()) {
        quantity = decimal(single.group(1));
        unit = unitCode(single.group(2));
        contentStart = i;
        contentEnd = i + 1;
        Matcher times = i > 0 ? MULTIPLIER.matcher(words.get(i - 1).folded()) : null;
        if (times != null && times.matches()) {
          quantity = quantity.multiply(decimal(times.group(1)));
          contentStart = i - 1;
        }
      } else if (i + 1 < words.size()
          && NUMBER.matcher(word).matches()
          && UNIT_WORD.matcher(words.get(i + 1).folded()).matches()) {
        quantity = decimal(word);
        unit = unitCode(words.get(i + 1).folded());
        contentStart = i;
        contentEnd = i + 2;
      }
    }
    if (quantity != null && quantity.signum() > 0) {
      words.subList(contentStart, contentEnd).clear();
    } else {
      quantity = null;
      unit = null;
    }
    words.removeIf(word -> NOISE.matcher(word.folded()).matches());

    String brand = null;
    Optional<Brands.Match> match = brands.longestMatch(words.stream().map(Word::folded).toList());
    if (match.isPresent()) {
      brand = match.get().name();
      words.subList(match.get().start(), match.get().end()).clear();
    }
    return new ProductText(displayName(words), brand, quantity, unit);
  }

  private String signName(LabelCandidates candidates, MoneyCandidate price) {
    TextLine line = price.line();
    List<Word> words = words(line);
    int before =
        line.text().substring(0, price.start()).isBlank()
            ? 0
            : line.text().substring(0, price.start()).strip().split(" ").length;
    List<Word> name = new ArrayList<>(words.subList(0, Math.min(before, words.size())));
    if (name.isEmpty() && line.index() > 0) {
      TextLine above = candidates.lines().get(line.index() - 1);
      if (letterShare(above.text()) >= 0.6) {
        name.addAll(words(above));
      }
    }
    name.removeIf(
        word -> NOISE.matcher(word.folded()).matches() || LABEL_WORDS.contains(word.folded()));
    return displayName(name);
  }

  private boolean isNameLine(LabelCandidates candidates, TextLine line) {
    String text = line.text();
    if (candidates.isCentsLine(line)
        || LabelCandidates.MEMBER.matcher(text).find()
        || LabelCandidates.MULTIBUY.matcher(text).find()
        || candidates.money().stream().anyMatch(c -> c.line() == line)) {
      return false;
    }
    long letters = text.chars().filter(Character::isLetter).count();
    boolean onlyLabelWords =
        Arrays.stream(text.split(" ")).allMatch(word -> LABEL_WORDS.contains(word));
    return letters >= 3 && letterShare(text) >= 0.6 && !onlyLabelWords;
  }

  private static double letterShare(String text) {
    long visible = text.chars().filter(c -> !Character.isWhitespace(c)).count();
    long letters = text.chars().filter(Character::isLetter).count();
    return visible == 0 ? 0 : (double) letters / visible;
  }

  private static List<Word> words(TextLine line) {
    String[] raw = line.raw().split(" ");
    String[] folded = line.text().split(" ");
    List<Word> words = new ArrayList<>();
    for (int i = 0; i < folded.length; i++) {
      if (!folded[i].isEmpty()) {
        words.add(new Word(raw.length == folded.length ? raw[i] : folded[i], folded[i]));
      }
    }
    return words;
  }

  /** Expands abbreviations and applies Portuguese title case; null when nothing is left. */
  private String displayName(List<Word> words) {
    List<String> shown = new ArrayList<>();
    for (Word word : words) {
      Optional<String> expansion = abbreviations.expand(word.folded());
      if (expansion.isPresent()) {
        shown.add(expansion.get());
      } else if (!shown.isEmpty() && CONNECTORS.contains(word.folded())) {
        shown.add(word.raw().toLowerCase(PT_BR));
      } else if (word.folded().length() <= 3 && !word.folded().matches(".*[AEIOU].*")) {
        shown.add(word.raw().toUpperCase(PT_BR));
      } else {
        String lower = word.raw().toLowerCase(PT_BR);
        shown.add(lower.substring(0, 1).toUpperCase(PT_BR) + lower.substring(1));
      }
    }
    String name = String.join(" ", shown).strip();
    return name.length() < 2 ? null : name;
  }

  private static BigDecimal decimal(String text) {
    return new BigDecimal(text.replace(',', '.'));
  }

  private static String unitCode(String printed) {
    return switch (printed) {
      case "GR", "G" -> "G";
      case "LT", "L" -> "L";
      case "UN", "UND" -> "UNIT";
      default -> printed;
    };
  }
}
