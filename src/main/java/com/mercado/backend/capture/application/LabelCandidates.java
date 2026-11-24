package com.mercado.backend.capture.application;

import com.mercado.backend.capture.application.MoneyCandidate.OfferRole;
import com.mercado.backend.catalog.model.Gtin;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic facts read from the text: money amounts with their printed basis and role, the
 * printed GTIN, and offer markers. Both interpreters rely on them: the rules build a reading from
 * them, and a model's reading is checked against them.
 */
public final class LabelCandidates {
  static final BigDecimal MAX_AMOUNT = new BigDecimal("9999.99");
  private static final BigDecimal MIN_AMOUNT = new BigDecimal("0.01");

  private static final Pattern MONEY =
      Pattern.compile("(?<![\\d.,])(R\\$\\s?)?(\\d{1,4}(?:\\.\\d{3})*)[,.](\\d{2})(?!\\d)");
  private static final Pattern SPLIT_SAME_LINE =
      Pattern.compile("^(R\\$\\s?)?(\\d{1,3}) (\\d{2})$");
  private static final Pattern INTEGER_PART = Pattern.compile("^(R\\$\\s?)?(\\d{1,3})$");
  private static final Pattern CENTS_PART = Pattern.compile("^(\\d{2})(?:\\s.*)?$");
  private static final Pattern NO_SEPARATOR = Pattern.compile("^(R\\$\\s?)?(\\d{3,4})$");
  private static final Pattern GTIN_DIGITS = Pattern.compile("(?<!\\d)\\d{8,14}(?!\\d)");

  private static final Pattern AFTER_PER_100_G =
      Pattern.compile("^\\s*(?:/|POR|A CADA|CADA)?\\s*100\\s?GR?\\b");
  private static final Pattern AFTER_PER_100_ML =
      Pattern.compile("^\\s*(?:/|POR|A CADA|CADA)?\\s*100\\s?ML\\b");
  private static final Pattern AFTER_KG =
      Pattern.compile("^\\s*(?:/\\s*|O\\s+|POR\\s+|A\\s+)?KG\\b");
  private static final Pattern AFTER_L =
      Pattern.compile("^\\s*(?:/\\s*|O\\s+|POR\\s+)?(?:LITRO|LT|L)\\b");
  private static final Pattern AFTER_UNIT =
      Pattern.compile("^\\s*(?:/\\s*|A\\s+|POR\\s+)?(?:UNIDADE|UNID|UND|UN|CADA)\\b");
  private static final Pattern BEFORE_PER_100_G = Pattern.compile("\\b100\\s?GR?\\s*[:=]?\\s*$");
  private static final Pattern BEFORE_PER_100_ML = Pattern.compile("\\b100\\s?ML\\s*[:=]?\\s*$");
  private static final Pattern BEFORE_KG = Pattern.compile("\\bKG\\s*[:=]?\\s*$");
  private static final Pattern BEFORE_L = Pattern.compile("\\b(?:LITRO|LT|L)\\s*[:=]?\\s*$");
  private static final Pattern BEFORE_UNIT =
      Pattern.compile("\\b(?:UNIDADE|UNID|UND|UN|CADA)\\s*[:=]?\\s*$");
  private static final Pattern BEFORE_KEYWORD =
      Pattern.compile(
          "\\b(?:DE|POR|CLUBE|CARTAO|APP|SOCIO|ASSINANTE|FIDELIDADE|OFERTA|PRECO|PROMOCAO)"
              + "\\s*[:=]?\\s*$");
  private static final Pattern FROM = Pattern.compile("\\bDE\\s*$");
  private static final Pattern TO = Pattern.compile("\\bPOR\\s*$");
  private static final Pattern CONTENT_AFTER = Pattern.compile("^\\s?(?:KG|GR|G|ML|LT|L)\\b");

  static final Pattern MEMBER =
      Pattern.compile("\\b(?:CLUBE|CARTAO|FIDELIDADE|APP|SOCIO|ASSINANTE)\\b");
  static final Pattern MULTIBUY =
      Pattern.compile("\\b(?:LEVE|PAGUE)\\b|\\bNA COMPRA DE\\b|\\b\\d+\\s?(?:UN|UNIDADES) POR\\b");

  private final List<TextLine> lines;
  private final List<MoneyCandidate> money;
  private final Gtin gtin;
  private final boolean multibuy;
  private final Set<Integer> centsLines;

  private LabelCandidates(
      List<TextLine> lines,
      List<MoneyCandidate> money,
      Gtin gtin,
      boolean multibuy,
      Set<Integer> centsLines) {
    this.lines = lines;
    this.money = money;
    this.gtin = gtin;
    this.multibuy = multibuy;
    this.centsLines = centsLines;
  }

  public static LabelCandidates from(List<TextLine> lines, LabelKind kind) {
    Set<Integer> centsLines = new HashSet<>();
    List<MoneyCandidate> money = new ArrayList<>();
    for (TextLine line : lines) {
      if (!centsLines.contains(line.index())) {
        money.addAll(readLine(line, lines, kind, centsLines));
      }
    }
    boolean multibuy = lines.stream().anyMatch(line -> MULTIBUY.matcher(line.text()).find());
    Gtin gtin = kind == LabelKind.SHELF_LABEL ? uniqueGtin(lines) : null;
    return new LabelCandidates(List.copyOf(lines), List.copyOf(money), gtin, multibuy, centsLines);
  }

  public List<TextLine> lines() {
    return lines;
  }

  public List<MoneyCandidate> money() {
    return money;
  }

  public Optional<Gtin> gtin() {
    return Optional.ofNullable(gtin);
  }

  public boolean multibuy() {
    return multibuy;
  }

  /** True for a line that only holds the cents of an amount printed on another line. */
  public boolean isCentsLine(TextLine line) {
    return centsLines.contains(line.index());
  }

  /** Candidates whose amount equals {@code amount}. */
  public List<MoneyCandidate> withAmount(BigDecimal amount) {
    return money.stream().filter(candidate -> candidate.amount().compareTo(amount) == 0).toList();
  }

  private static List<MoneyCandidate> readLine(
      TextLine line, List<TextLine> lines, LabelKind kind, Set<Integer> centsLines) {
    String text = line.text();
    List<int[]> spans = new ArrayList<>();
    List<BigDecimal> amounts = new ArrayList<>();
    List<Boolean> symbols = new ArrayList<>();
    Matcher matcher = MONEY.matcher(text);
    while (matcher.find()) {
      spans.add(new int[] {matcher.start(), matcher.end()});
      amounts.add(new BigDecimal(matcher.group(2).replace(".", "") + "." + matcher.group(3)));
      symbols.add(matcher.group(1) != null);
    }
    List<MoneyCandidate> found = new ArrayList<>();
    for (int i = 0; i < spans.size(); i++) {
      int start = spans.get(i)[0];
      int end = spans.get(i)[1];
      String before = text.substring(i == 0 ? 0 : spans.get(i - 1)[1], start);
      String after =
          text.substring(
              end, Math.min(i + 1 < spans.size() ? spans.get(i + 1)[0] : text.length(), end + 12));
      boolean symbol = symbols.get(i);
      boolean alone = text.substring(0, start).isBlank() && text.substring(end).isBlank();
      Basis basis = basis(before, after, line, lines);
      if (!symbol && kind == LabelKind.SHELF_LABEL && CONTENT_AFTER.matcher(after).find()) {
        continue; // "1,50 KG" without R$ or a slash on a shelf label is package content
      }
      boolean accepted =
          symbol
              || alone
              || kind == LabelKind.PRODUCE_SIGN
              || basis.unit() != null
              || BEFORE_KEYWORD.matcher(before).find()
              || onlyMarkerAfter(text, start, after);
      if (accepted && inRange(amounts.get(i))) {
        found.add(
            new MoneyCandidate(
                amounts.get(i),
                line,
                start,
                end,
                symbol,
                basis.unit(),
                basis.per100(),
                MEMBER.matcher(before).find() || (spans.size() == 1 && MEMBER.matcher(text).find()),
                i == 0 && offerContinues(line, lines) ? OfferRole.TO : role(before),
                false,
                false));
      }
    }
    if (!spans.isEmpty()) {
      return found;
    }
    return splitAmount(line, lines, kind, centsLines).map(List::of).orElse(List.of());
  }

  /** "R$ 4 79", "4" + a smaller "79" to its right, or a large "479" read without separator. */
  private static Optional<MoneyCandidate> splitAmount(
      TextLine line, List<TextLine> lines, LabelKind kind, Set<Integer> centsLines) {
    String text = line.text();
    Matcher same = SPLIT_SAME_LINE.matcher(text);
    if (same.matches()) {
      return Optional.of(
          split(line, lines, text, same.group(1) != null, same.group(2), same.group(3), false));
    }
    Matcher integer = INTEGER_PART.matcher(text);
    if (integer.matches()) {
      for (TextLine other : lines) {
        Matcher cents = CENTS_PART.matcher(other.text());
        if (other != line && cents.matches() && isRaisedCents(line, other)) {
          centsLines.add(other.index());
          return Optional.of(
              split(
                  line,
                  lines,
                  text,
                  integer.group(1) != null,
                  integer.group(2),
                  cents.group(1),
                  false));
        }
      }
    }
    Matcher bare = NO_SEPARATOR.matcher(text);
    if (bare.matches() && line.relHeight() >= 0.8) {
      String digits = bare.group(2);
      return Optional.of(
          split(
              line,
              lines,
              text,
              bare.group(1) != null,
              digits.substring(0, digits.length() - 2),
              digits.substring(digits.length() - 2),
              true));
    }
    return Optional.empty();
  }

  private static MoneyCandidate split(
      TextLine line,
      List<TextLine> lines,
      String text,
      boolean symbol,
      String integer,
      String cents,
      boolean inferred) {
    Basis basis = basis("", "", line, lines);
    return new MoneyCandidate(
        new BigDecimal(integer + "." + cents),
        line,
        0,
        text.length(),
        symbol,
        basis.unit(),
        basis.per100(),
        MEMBER.matcher(text).find(),
        OfferRole.NONE,
        !inferred,
        inferred);
  }

  /** Cents printed small, top-aligned and to the right of the integer part. */
  private static boolean isRaisedCents(TextLine integer, TextLine cents) {
    int smaller = Math.min(integer.height(), cents.height());
    return cents.left() >= integer.left() + integer.width() / 2
        && cents.left() <= integer.right() + integer.height()
        && Math.abs(cents.top() - integer.top()) <= 0.3 * smaller
        && cents.height() <= 0.7 * integer.height();
  }

  private record Basis(PriceUnit unit, boolean per100) {}

  private static Basis basis(String before, String after, TextLine line, List<TextLine> lines) {
    Basis afterBasis = afterBasis(after);
    if (afterBasis != null) {
      return afterBasis;
    }
    if (BEFORE_PER_100_G.matcher(before).find()) return new Basis(PriceUnit.KG, true);
    if (BEFORE_PER_100_ML.matcher(before).find()) return new Basis(PriceUnit.L, true);
    if (BEFORE_KG.matcher(before).find()) return new Basis(PriceUnit.KG, false);
    if (BEFORE_L.matcher(before).find()) return new Basis(PriceUnit.L, false);
    if (BEFORE_UNIT.matcher(before).find()) return new Basis(PriceUnit.UNIT, false);
    if (after.isBlank() && line.index() + 1 < lines.size()) {
      String next = lines.get(line.index() + 1).text();
      if (next.length() <= 6
          && !next.isEmpty()
          && !Character.isDigit(next.charAt(0))
          && !next.startsWith("R$")) {
        Basis nextBasis = afterBasis(next);
        // A unit marker alone under the price ("UNID") names how it is sold: still the price.
        if (nextBasis != null && nextBasis.unit() != PriceUnit.UNIT) {
          return nextBasis;
        }
      }
    }
    return new Basis(null, false);
  }

  private static Basis afterBasis(String after) {
    if (AFTER_PER_100_G.matcher(after).find()) return new Basis(PriceUnit.KG, true);
    if (AFTER_PER_100_ML.matcher(after).find()) return new Basis(PriceUnit.L, true);
    if (AFTER_KG.matcher(after).find()) return new Basis(PriceUnit.KG, false);
    if (AFTER_L.matcher(after).find()) return new Basis(PriceUnit.L, false);
    if (AFTER_UNIT.matcher(after).find()) return new Basis(PriceUnit.UNIT, false);
    return null;
  }

  private static boolean onlyMarkerAfter(String text, int start, String after) {
    return text.substring(0, start).isBlank() && afterBasis(after) != null;
  }

  /** A line such as "DE R$ 15,90 POR" makes the first amount of the next line the offer price. */
  private static boolean offerContinues(TextLine line, List<TextLine> lines) {
    if (line.index() == 0 || !line.text().substring(0, firstMoney(line.text())).isBlank()) {
      return false;
    }
    String previous = lines.get(line.index() - 1).text();
    return TO.matcher(previous).find() && MONEY.matcher(previous).find();
  }

  private static int firstMoney(String text) {
    Matcher money = MONEY.matcher(text);
    return money.find() ? money.start() : 0;
  }

  private static OfferRole role(String before) {
    if (FROM.matcher(before).find()) return OfferRole.FROM;
    if (TO.matcher(before).find()) return OfferRole.TO;
    return OfferRole.NONE;
  }

  private static boolean inRange(BigDecimal amount) {
    return amount.compareTo(MIN_AMOUNT) >= 0 && amount.compareTo(MAX_AMOUNT) <= 0;
  }

  private static Gtin uniqueGtin(List<TextLine> lines) {
    Set<String> valid = new LinkedHashSet<>();
    Gtin first = null;
    for (TextLine line : lines) {
      Matcher digits = GTIN_DIGITS.matcher(line.text());
      while (digits.find()) {
        try {
          Gtin gtin = Gtin.parse(digits.group());
          if (valid.add(gtin.normalized()) && first == null) {
            first = gtin;
          }
        } catch (IllegalArgumentException notAGtin) {
          // Prices, weights and dates are digits too; only valid global codes count.
        }
      }
    }
    return valid.size() == 1 ? first : null;
  }
}
