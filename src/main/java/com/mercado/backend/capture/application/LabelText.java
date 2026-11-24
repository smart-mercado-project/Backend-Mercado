package com.mercado.backend.capture.application;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Normalizes OCR lines and puts them in reading order. */
public final class LabelText {
  private static final Pattern MARKS = Pattern.compile("\\p{M}+");
  private static final Pattern SPACES = Pattern.compile("\\s+");
  private static final Pattern NUMERIC_TOKEN =
      Pattern.compile("(R?\\$?)([\\dOISLB.,]+?)(KG|GR|G|ML|LT|L|UND|UN|)");

  /** OCR reads the {@code R$} sign as RS, R5 or AS; only right before an amount is it the sign. */
  private static final Pattern MISREAD_CURRENCY =
      Pattern.compile("(?<![A-Z\\d])(?:RS|R5|AS)(\\s?)(?=\\d{1,4}(?:\\.\\d{3})*[,.]\\d{2}(?!\\d))");

  /** Lines whose vertical centers differ by less than this share of the shorter height align. */
  private static final double SAME_BAND = 0.4;

  private LabelText() {}

  /** Uppercase, accent-free and whitespace-collapsed; the form used to match words. */
  public static String fold(String text) {
    String decomposed = Normalizer.normalize(text, Normalizer.Form.NFD);
    String plain = MARKS.matcher(decomposed).replaceAll("");
    return SPACES.matcher(plain.toUpperCase(Locale.ROOT)).replaceAll(" ").strip();
  }

  /** Sorts lines top to bottom (left to right within a band) and normalizes their text. */
  public static List<TextLine> normalize(List<RawLine> lines) {
    List<RawLine> byTop =
        lines.stream()
            .sorted(Comparator.comparingInt(RawLine::top).thenComparingInt(RawLine::left))
            .toList();
    List<List<RawLine>> bands = new ArrayList<>();
    for (RawLine line : byTop) {
      List<RawLine> band = bands.isEmpty() ? null : bands.getLast();
      if (band != null && sameBand(band.getFirst(), line)) {
        band.add(line);
      } else {
        bands.add(new ArrayList<>(List.of(line)));
      }
    }
    int tallest = lines.stream().mapToInt(RawLine::height).max().orElse(1);
    List<TextLine> ordered = new ArrayList<>();
    for (List<RawLine> band : bands) {
      band.sort(Comparator.comparingInt(RawLine::left));
      for (RawLine line : band) {
        ordered.add(
            new TextLine(
                ordered.size(),
                SPACES.matcher(line.text()).replaceAll(" ").strip(),
                fixDigits(fixCurrency(fold(line.text()))),
                line.left(),
                line.top(),
                line.width(),
                line.height(),
                (double) line.height() / Math.max(tallest, 1)));
      }
    }
    return ordered;
  }

  private static boolean sameBand(RawLine first, RawLine line) {
    double firstCenter = first.top() + first.height() / 2.0;
    double center = line.top() + line.height() / 2.0;
    return Math.abs(center - firstCenter) < SAME_BAND * Math.min(first.height(), line.height());
  }

  private static String fixCurrency(String folded) {
    return MISREAD_CURRENCY.matcher(folded).replaceAll("R\\$$1");
  }

  /**
   * Replaces letters OCR confuses with digits (O→0, I/L→1, S→5, B→8), only next to a digit and only
   * inside numeric tokens. A token (split at spaces and slashes) is numeric when it contains a
   * digit and, apart from an optional {@code R$} prefix and unit suffix, holds only digits,
   * separators and confusable letters. Words such as {@code BIS} or {@code SKOL350ML} stay intact;
   * {@code 1O,9O} becomes {@code 10,90} and {@code 5OOG} becomes {@code 500G}. A trailing {@code L}
   * after digits is a litre, not a one.
   */
  static String fixDigits(String folded) {
    StringBuilder result = new StringBuilder(folded.length());
    StringBuilder token = new StringBuilder();
    for (char c : folded.toCharArray()) {
      if (c == ' ' || c == '/') {
        result.append(fixIfNumeric(token.toString())).append(c);
        token.setLength(0);
      } else {
        token.append(c);
      }
    }
    return result.append(fixIfNumeric(token.toString())).toString();
  }

  private static String fixIfNumeric(String token) {
    if (token.chars().noneMatch(Character::isDigit)) {
      return token;
    }
    Matcher parts = NUMERIC_TOKEN.matcher(token);
    if (!parts.matches()) {
      return token;
    }
    return parts.group(1) + fixToken(parts.group(2)) + parts.group(3);
  }

  private static String fixToken(String token) {
    char[] chars = token.toCharArray();
    for (int pass = 0; pass < 2; pass++) {
      for (int i = 0; i < chars.length; i++) {
        int at = pass == 0 ? i : chars.length - 1 - i;
        char digit = digitFor(chars, at);
        if (digit != 0 && touchesDigit(chars, at)) {
          chars[at] = digit;
        }
      }
    }
    return new String(chars);
  }

  private static char digitFor(char[] chars, int at) {
    return switch (chars[at]) {
      case 'O' -> '0';
      case 'I' -> '1';
      // A litre sign right after a quantity ("2L") is not a digit; elsewhere it is a one.
      case 'L' -> at + 1 < chars.length && isDigitOrSeparator(chars[at + 1]) ? '1' : 0;
      case 'S' -> '5';
      case 'B' -> '8';
      default -> 0;
    };
  }

  private static boolean touchesDigit(char[] chars, int at) {
    return (at > 0 && Character.isDigit(chars[at - 1]))
        || (at + 1 < chars.length && Character.isDigit(chars[at + 1]));
  }

  private static boolean isDigitOrSeparator(char c) {
    return Character.isDigit(c) || c == ',' || c == '.';
  }
}
