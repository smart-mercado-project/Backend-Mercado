package com.mercado.backend.capture.application;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** Expands abbreviations printed on labels, such as {@code BISC} into {@code Biscoito}. */
public final class AbbreviationDictionary {
  static final String RESOURCE = "capture/abbreviations.tsv";

  private final Map<String, String> expansions;

  public AbbreviationDictionary(Map<String, String> expansions) {
    Map<String, String> folded = new HashMap<>();
    expansions.forEach((key, value) -> folded.put(LabelText.fold(key), value));
    this.expansions = Map.copyOf(folded);
  }

  public static AbbreviationDictionary load() {
    try (InputStream stream =
        AbbreviationDictionary.class.getClassLoader().getResourceAsStream(RESOURCE)) {
      if (stream == null) {
        throw new IllegalStateException("Missing " + RESOURCE);
      }
      Map<String, String> entries = new HashMap<>();
      BufferedReader reader =
          new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
      for (String line = reader.readLine(); line != null; line = reader.readLine()) {
        if (line.isBlank() || line.startsWith("#")) {
          continue;
        }
        String[] parts = line.split("\t", 2);
        if (parts.length == 2 && !parts[0].isBlank() && !parts[1].isBlank()) {
          entries.put(parts[0].strip(), parts[1].strip());
        }
      }
      return new AbbreviationDictionary(entries);
    } catch (IOException exception) {
      throw new UncheckedIOException(exception);
    }
  }

  /** The expansion of a word (case and accents ignored, a trailing dot dropped). */
  public Optional<String> expand(String word) {
    String key = LabelText.fold(word);
    if (key.endsWith(".")) {
      key = key.substring(0, key.length() - 1);
    }
    return Optional.ofNullable(expansions.get(key));
  }
}
