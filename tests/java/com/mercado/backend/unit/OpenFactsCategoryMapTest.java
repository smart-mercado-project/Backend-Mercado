package com.mercado.backend.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.mercado.backend.integration.openfacts.OpenFactsCategoryMap;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class OpenFactsCategoryMapTest {
  @Test
  void everyMappedSlugExistsInTheSeededTaxonomy() throws IOException {
    Set<String> seeded = new HashSet<>();
    try (InputStream input =
        getClass().getResourceAsStream("/db/migration/V2__create_reference_data.sql")) {
      Matcher slugs =
          Pattern.compile("'([a-z0-9-]+)', \\d+\\)")
              .matcher(new String(input.readAllBytes(), StandardCharsets.UTF_8));
      while (slugs.find()) {
        seeded.add(slugs.group(1));
      }
    }

    assertThat(seeded).hasSize(70);
    assertThat(seeded).containsAll(OpenFactsCategoryMap.load().slugs());
  }

  @Test
  void mostSpecificMappedTagWinsAndTagsAreCaseInsensitive() {
    OpenFactsCategoryMap map =
        OpenFactsCategoryMap.fromTagsBySlug(
            Map.of(
                "dairy-and-deli",
                List.of("en:dairies"),
                "dairy-and-deli-milk",
                List.of("en:milks")));

    assertThat(map.slugFor(List.of("en:dairies", "en:milks", "en:unknown")))
        .contains("dairy-and-deli-milk");
    assertThat(map.slugFor(List.of("EN:Dairies"))).contains("dairy-and-deli");
    assertThat(map.slugFor(List.of("pt:bebida"))).isEmpty();
  }

  @Test
  void aTagCannotBelongToTwoSlugs() {
    assertThatThrownBy(
            () ->
                OpenFactsCategoryMap.fromTagsBySlug(
                    Map.of("a", List.of("en:x"), "b", List.of("en:x"))))
        .isInstanceOf(IllegalStateException.class);
  }
}
