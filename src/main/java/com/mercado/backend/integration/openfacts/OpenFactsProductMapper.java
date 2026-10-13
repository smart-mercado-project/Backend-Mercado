package com.mercado.backend.integration.openfacts;

import com.mercado.backend.catalog.application.port.ExternalProduct;
import com.mercado.backend.catalog.model.Gtin;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Translates an Open Facts product into the catalog port's vocabulary. Prices are never read.
 * Package contents use only the normalized {@code product_quantity} pair, never the free-text
 * {@code quantity}.
 */
public final class OpenFactsProductMapper {
  private static final BigDecimal MAX_QUANTITY = new BigDecimal("1000000000");

  private final OpenFactsCategoryMap categories;
  private final JsonMapper json;

  public OpenFactsProductMapper(OpenFactsCategoryMap categories, JsonMapper json) {
    this.categories = categories;
    this.json = json;
  }

  /** Returns empty when the record has no usable product name. */
  public Optional<ExternalProduct> map(String sourceCode, Gtin gtin, JsonNode product) {
    Optional<String> name =
        firstNonBlank(
            text(product, "product_name_pt"),
            text(product, "product_name"),
            text(product, "generic_name"));
    if (name.isEmpty()) {
      return Optional.empty();
    }
    PackageContent content = packageContent(product).orElse(null);
    return Optional.of(
        new ExternalProduct(
            gtin,
            sourceCode,
            name.get(),
            firstBrand(text(product, "brands")),
            null,
            content == null ? null : content.quantity(),
            content == null ? null : content.unitCode(),
            categories.slugFor(tags(product.path("categories_tags"))).orElse(null),
            text(product, "image_front_url"),
            modifiedAt(product.path("last_modified_t")),
            evidence(product)));
  }

  private Optional<PackageContent> packageContent(JsonNode product) {
    BigDecimal amount = decimal(product.path("product_quantity"));
    String unit = text(product, "product_quantity_unit");
    if (amount == null || unit == null || amount.signum() <= 0) {
      return Optional.empty();
    }
    PackageContent content =
        switch (unit.strip().toLowerCase(Locale.ROOT)) {
          case "g" -> new PackageContent(amount, "G");
          case "kg" -> new PackageContent(amount, "KG");
          case "mg" -> new PackageContent(amount.movePointLeft(3), "G");
          case "ml" -> new PackageContent(amount, "ML");
          case "cl" -> new PackageContent(amount.movePointRight(1), "ML");
          case "dl" -> new PackageContent(amount.movePointRight(2), "ML");
          case "l" -> new PackageContent(amount, "L");
          default -> null;
        };
    if (content == null || content.quantity().compareTo(MAX_QUANTITY) >= 0) {
      return Optional.empty();
    }
    BigDecimal scaled = content.quantity().setScale(6, RoundingMode.HALF_UP).stripTrailingZeros();
    return scaled.signum() > 0
        ? Optional.of(new PackageContent(scaled, content.unitCode()))
        : Optional.empty();
  }

  /** Keeps only the requested fields as evidence, so lookups and imports store the same shape. */
  private String evidence(JsonNode product) {
    ObjectNode kept = json.createObjectNode();
    for (String field : OpenFactsClient.FIELDS.split(",")) {
      JsonNode value = product.path(field);
      if (!value.isMissingNode()) {
        kept.set(field, value);
      }
    }
    return json.writeValueAsString(kept);
  }

  private static String text(JsonNode node, String field) {
    JsonNode value = node.path(field);
    if (value.isMissingNode() || value.isNull()) {
      return null;
    }
    String text = value.asString().strip();
    return text.isEmpty() ? null : text;
  }

  private static BigDecimal decimal(JsonNode node) {
    if (node.isNumber()) {
      return node.decimalValue();
    }
    if (node.isString()) {
      try {
        return new BigDecimal(node.asString().strip().replace(',', '.'));
      } catch (NumberFormatException exception) {
        return null;
      }
    }
    return null;
  }

  private static Instant modifiedAt(JsonNode node) {
    return node.isNumber() && node.asLong() > 0 ? Instant.ofEpochSecond(node.asLong()) : null;
  }

  private static List<String> tags(JsonNode node) {
    List<String> tags = new ArrayList<>();
    if (node.isArray()) {
      node.forEach(tag -> tags.add(tag.asString()));
    }
    return tags;
  }

  private static String firstBrand(String brands) {
    if (brands == null) {
      return null;
    }
    String first = brands.split(",")[0].strip();
    return first.isEmpty() ? null : first;
  }

  @SafeVarargs
  private static Optional<String> firstNonBlank(String... values) {
    for (String value : values) {
      if (value != null && !value.isBlank()) {
        return Optional.of(value);
      }
    }
    return Optional.empty();
  }

  private record PackageContent(BigDecimal quantity, String unitCode) {}
}
