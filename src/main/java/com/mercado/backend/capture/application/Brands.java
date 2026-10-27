package com.mercado.backend.capture.application;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** A snapshot of known brands, matched against label words regardless of case and accents. */
public final class Brands {
  static final int MAX_WORDS = 4;

  private final Map<String, String> byFoldedName;

  private Brands(Map<String, String> byFoldedName) {
    this.byFoldedName = Map.copyOf(byFoldedName);
  }

  /** Later entries do not replace an earlier spelling of the same brand. */
  public static Brands of(Collection<String> names) {
    Map<String, String> index = new HashMap<>();
    for (String name : names) {
      if (name != null && !name.isBlank()) {
        index.putIfAbsent(LabelText.fold(name), name.strip());
      }
    }
    return new Brands(index);
  }

  /** The words {@code [start, end)} that form the longest known brand, and its display name. */
  public record Match(int start, int end, String name) {}

  /** Finds the longest run of up to four consecutive words that names a known brand. */
  public Optional<Match> longestMatch(List<String> foldedWords) {
    for (int size = Math.min(MAX_WORDS, foldedWords.size()); size >= 1; size--) {
      for (int start = 0; start + size <= foldedWords.size(); start++) {
        String name = byFoldedName.get(String.join(" ", foldedWords.subList(start, start + size)));
        if (name != null) {
          return Optional.of(new Match(start, start + size, name));
        }
      }
    }
    return Optional.empty();
  }

  /** The display spelling of a brand read on a label, if it is known. */
  public Optional<String> find(String name) {
    return Optional.ofNullable(byFoldedName.get(LabelText.fold(name)));
  }
}
