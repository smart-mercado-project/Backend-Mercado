package com.mercado.backend.catalog.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "product_identifiers")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProductIdentifier {
  @Id private UUID id;

  @Column(name = "sku_id", nullable = false)
  private UUID skuId;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  private IdentifierType type;

  @Column(nullable = false, length = 14)
  private String value;

  @Column(name = "normalized_value", nullable = false, unique = true, length = 14)
  private String normalizedValue;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  public static ProductIdentifier of(UUID skuId, Gtin gtin, Instant now) {
    ProductIdentifier identifier = new ProductIdentifier();
    identifier.id = UUID.randomUUID();
    identifier.skuId = skuId;
    identifier.type = gtin.type();
    identifier.value = gtin.value();
    identifier.normalizedValue = gtin.normalized();
    identifier.createdAt = now;
    return identifier;
  }

  /** Reassigns an unverified legacy code after a catalog source supplies the presentation. */
  public void reassignTo(UUID skuId) {
    this.skuId = Objects.requireNonNull(skuId, "skuId is required");
  }
}
