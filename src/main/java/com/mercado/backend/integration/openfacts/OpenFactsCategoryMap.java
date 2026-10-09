package com.mercado.backend.integration.openfacts;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.yaml.snakeyaml.Yaml;

/**
 * Maps Open Facts category tags to Mercadô category slugs. The YAML file lists, for each Mercadô
 * slug, the Open Facts tags that mean it. A tag may belong to only one slug.
 */
public final class OpenFactsCategoryMap {
  public static final String RESOURCE = "integration/openfacts/categories.yml";

  private final Map<String, String> slugByTag;

  private OpenFactsCategoryMap(Map<String, String> slugByTag) {
    this.slugByTag = Map.copyOf(slugByTag);
  }

  public static OpenFactsCategoryMap load() {
    try (InputStream input =
        OpenFactsCategoryMap.class.getClassLoader().getResourceAsStream(RESOURCE)) {
      if (input == null) {
        throw new IllegalStateException("Missing resource " + RESOURCE);
      }
      Map<String, List<String>> tagsBySlug = new Yaml().load(input);
      return fromTagsBySlug(tagsBySlug);
    } catch (IOException exception) {
      throw new UncheckedIOException(exception);
    }
  }

  public static OpenFactsCategoryMap fromTagsBySlug(Map<String, List<String>> tagsBySlug) {
    Map<String, String> slugByTag = new HashMap<>();
    tagsBySlug.forEach(
        (slug, tags) -> {
          for (String tag : tags) {
            String previous = slugByTag.put(tag.toLowerCase(Locale.ROOT), slug);
            if (previous != null) {
              throw new IllegalStateException(
                  "Open Facts tag " + tag + " is mapped to both " + previous + " and " + slug);
            }
          }
        });
    return new OpenFactsCategoryMap(slugByTag);
  }

  /**
   * Picks the slug of the most specific mapped tag. Open Facts lists categories from the most
   * general to the most specific, so the list is read from the end.
   */
  public Optional<String> slugFor(List<String> categoryTags) {
    for (int i = categoryTags.size() - 1; i >= 0; i--) {
      String slug = slugByTag.get(categoryTags.get(i).toLowerCase(Locale.ROOT));
      if (slug != null) {
        return Optional.of(slug);
      }
    }
    return Optional.empty();
  }

  public Set<String> slugs() {
    return Set.copyOf(slugByTag.values());
  }
}
