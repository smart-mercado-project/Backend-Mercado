package com.mercado.backend.flows;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.InstanceOfAssertFactories.LIST;

import com.mercado.backend.support.IntegrationTestSupport;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/** GET /api/capture/produce: the produce reference list. */
class ProduceListFlowTest extends IntegrationTestSupport {
  private static final String PRODUCE = "/api/capture/produce";

  @Test
  void listsSpeciesWithTheirVarietiesSynonymsCategoryAndUnit() {
    ResponseEntity<Map> response =
        request(HttpMethod.GET, PRODUCE, null, registerUser(), Map.class);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(response.getHeaders().getCacheControl()).contains("max-age=600", "private");
    @SuppressWarnings("unchecked")
    List<Map<String, Object>> items = (List<Map<String, Object>>) response.getBody().get("items");
    assertThat(items).hasSizeGreaterThan(30);

    Map<String, Object> mandioca = item(items, "mandioca");
    assertThat(mandioca)
        .containsEntry("name", "Mandioca")
        .containsEntry("species", "mandioca")
        .containsEntry("defaultUnit", "KG")
        .containsEntry(
            "category",
            Map.of(
                "slug",
                "produce-vegetables",
                "name",
                "Vegetables",
                "path",
                "Produce > Vegetables"));
    assertThat(mandioca.get("aliases")).asInstanceOf(LIST).contains("macaxeira", "aipim");

    assertThat(item(items, "banana-prata")).containsEntry("species", "banana");
    assertThat(item(items, "alface-crespa")).containsEntry("defaultUnit", "UNIT");
    assertThat(items.indexOf(item(items, "banana")))
        .as("a species comes before its varieties")
        .isLessThan(items.indexOf(item(items, "banana-prata")));
  }

  @Test
  void requiresAuthentication() {
    assertThat(get(PRODUCE, null).status()).isEqualTo(HttpStatus.UNAUTHORIZED);
  }

  private static Map<String, Object> item(List<Map<String, Object>> items, String slug) {
    return items.stream().filter(item -> slug.equals(item.get("slug"))).findFirst().orElseThrow();
  }
}
