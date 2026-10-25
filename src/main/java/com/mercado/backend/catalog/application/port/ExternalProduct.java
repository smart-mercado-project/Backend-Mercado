package com.mercado.backend.catalog.application.port;

import com.mercado.backend.catalog.model.Gtin;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

/**
 * A provider-neutral product description, already expressed in Mercadô's vocabulary.
 *
 * @param sourceCode code of the registered source that answered, such as {@code open-food-facts}
 * @param packageUnitCode Mercadô unit code such as {@code G} or {@code ML}; paired with the
 *     quantity
 * @param categorySlug Mercadô category slug, or null when the adapter could not map one
 * @param rawPayload provider response kept as evidence; opaque to the core
 */
public record ExternalProduct(
    Gtin gtin,
    String sourceCode,
    String name,
    String brand,
    String variant,
    BigDecimal packageQuantity,
    String packageUnitCode,
    String categorySlug,
    String imageUrl,
    Instant sourceModifiedAt,
    String rawPayload) {

  public ExternalProduct {
    Objects.requireNonNull(gtin, "gtin is required");
    Objects.requireNonNull(sourceCode, "sourceCode is required");
    Objects.requireNonNull(rawPayload, "rawPayload is required");
    if (name == null || name.isBlank()) {
      throw new IllegalArgumentException("An external product needs a name");
    }
    if ((packageQuantity == null) != (packageUnitCode == null)) {
      throw new IllegalArgumentException("package quantity and unit go together");
    }
  }
}
