package com.mercado.backend.common.repository;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;

/**
 * Accent- and case-insensitive matching in PostgreSQL without extensions: columns are lowered and
 * Portuguese accents are translated to plain letters; search terms get the same treatment in Java.
 */
public final class TextSearch {
  private static final String ACCENTED = "áàâãäéèêëíìîïóòôõöúùûüçñ";
  private static final String PLAIN = "aaaaaeeeeiiiiooooouuuucn";

  private TextSearch() {}

  /** SQL condition "column contains :param", with LIKE wildcards in the term escaped. */
  public static String contains(String column, String param) {
    return "translate(lower("
        + column
        + "), '"
        + ACCENTED
        + "', '"
        + PLAIN
        + "') LIKE :"
        + param
        + " ESCAPE '\\'";
  }

  /** The bind value for {@link #contains}. */
  public static String containsPattern(String term) {
    return "%" + term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
  }

  /** Lowercase, accent-free words of a query; empty for a blank query. */
  public static List<String> terms(String query) {
    if (query == null || query.isBlank()) {
      return List.of();
    }
    String normalized =
        Normalizer.normalize(query.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
            .replaceAll("\\p{M}", "");
    return List.of(normalized.strip().split("\\s+"));
  }
}
