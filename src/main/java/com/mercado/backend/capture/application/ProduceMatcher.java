package com.mercado.backend.capture.application;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Finds the produce item a sign names. Words are compared accent-free and singular, after expanding
 * label abbreviations ({@code TOM} becomes tomate), against each item's name and regional synonyms
 * ({@code MACAXEIRA} is mandioca). The longest match wins, so "banana prata" picks the variety over
 * the species.
 */
public final class ProduceMatcher {
  private record Phrase(List<String> words, int order, ProduceItemView item) {}

  private final List<Phrase> phrases;
  private final AbbreviationDictionary abbreviations;

  public ProduceMatcher(List<ProduceItemView> items, AbbreviationDictionary abbreviations) {
    this.abbreviations = abbreviations;
    List<Phrase> all = new ArrayList<>();
    for (int order = 0; order < items.size(); order++) {
      ProduceItemView item = items.get(order);
      all.add(new Phrase(words(item.name()), order, item));
      for (String alias : item.aliases()) {
        all.add(new Phrase(words(alias), order, item));
      }
    }
    all.removeIf(phrase -> phrase.words().isEmpty());
    all.sort(
        Comparator.comparingInt((Phrase phrase) -> phrase.words().size())
            .reversed()
            .thenComparingInt(Phrase::order));
    this.phrases = List.copyOf(all);
  }

  public Optional<ProduceItemView> match(String text) {
    if (text == null || text.isBlank()) {
      return Optional.empty();
    }
    List<String> read = new ArrayList<>();
    for (String word : words(text)) {
      String expanded = abbreviations.expand(word).map(LabelText::fold).orElse(word);
      read.addAll(words(expanded));
    }
    for (Phrase phrase : phrases) {
      if (contains(read, phrase.words())) {
        return Optional.of(phrase.item());
      }
    }
    return Optional.empty();
  }

  private static boolean contains(List<String> read, List<String> phrase) {
    for (int start = 0; start + phrase.size() <= read.size(); start++) {
      if (read.subList(start, start + phrase.size()).equals(phrase)) {
        return true;
      }
    }
    return false;
  }

  /** Accent-free uppercase words in singular form ("LIMÕES" becomes "LIMAO"). */
  static List<String> words(String text) {
    return Arrays.stream(LabelText.fold(text).split("[^A-Z0-9]+"))
        .filter(word -> !word.isEmpty())
        .map(ProduceMatcher::singular)
        .toList();
  }

  private static String singular(String word) {
    if (word.length() > 4
        && (word.endsWith("OES") || word.endsWith("AES") || word.endsWith("AOS"))) {
      return word.substring(0, word.length() - 3) + "AO";
    }
    if (word.length() > 3 && word.endsWith("S")) {
      return word.substring(0, word.length() - 1);
    }
    return word;
  }
}
