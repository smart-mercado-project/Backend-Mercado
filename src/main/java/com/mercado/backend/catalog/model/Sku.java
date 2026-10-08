package com.mercado.backend.catalog.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "skus")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Sku {
  @Id private UUID id;

  @Column(name = "product_id", nullable = false)
  private UUID productId;

  @Column(length = 160)
  private String variant;

  @Column(name = "package_quantity", precision = 18, scale = 6)
  private BigDecimal packageQuantity;

  @Column(name = "package_unit_id")
  private UUID packageUnitId;

  @Enumerated(EnumType.STRING)
  @Column(name = "selling_mode", nullable = false, length = 24)
  private SellingMode sellingMode;

  @Enumerated(EnumType.STRING)
  @Column(name = "catalog_status", nullable = false, length = 16)
  private CatalogStatus catalogStatus;

  @Enumerated(EnumType.STRING)
  @Column(name = "catalog_source", nullable = false, length = 24)
  private CatalogSource catalogSource;

  @Column(name = "external_source_id", length = 160)
  private String externalSourceId;

  @Column(name = "source_synced_at")
  private Instant sourceSyncedAt;

  @Column(name = "image_url", columnDefinition = "text")
  private String imageUrl;

  @Column(nullable = false)
  private boolean active = true;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;
}
