package com.mercado.backend.catalog.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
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

  /** External catalog that supplied this SKU; absent when a shopper created it. */
  @Column(name = "external_source_code", length = 40)
  private String externalSourceCode;

  /** Shopper who created this SKU for an unknown code; absent for external catalog SKUs. */
  @Column(name = "created_by_user_id")
  private UUID createdByUserId;

  @Column(name = "image_url", columnDefinition = "text")
  private String imageUrl;

  @Column(nullable = false)
  private boolean active = true;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  /** Creates a PROVISIONAL SKU supplied by an external catalog. */
  public static Sku fromExternalSource(
      UUID productId,
      String variant,
      BigDecimal packageQuantity,
      UUID packageUnitId,
      String externalSourceCode,
      String imageUrl,
      Instant now) {
    Sku sku = provisional(productId, now);
    sku.externalSourceCode = Objects.requireNonNull(externalSourceCode, "source is required");
    sku.describe(variant, packageQuantity, packageUnitId, imageUrl, now);
    return sku;
  }

  /** Creates a PROVISIONAL SKU entered by a shopper for a code no catalog knows. */
  public static Sku createdByShopper(
      UUID productId,
      String variant,
      BigDecimal packageQuantity,
      UUID packageUnitId,
      UUID userId,
      Instant now) {
    Sku sku = provisional(productId, now);
    sku.createdByUserId = Objects.requireNonNull(userId, "userId is required");
    sku.describe(variant, packageQuantity, packageUnitId, null, now);
    return sku;
  }

  /** True when a synchronization from {@code sourceCode} may overwrite this SKU. */
  public boolean acceptsUpdatesFrom(String sourceCode) {
    return catalogStatus == CatalogStatus.PROVISIONAL
        && Objects.equals(externalSourceCode, sourceCode);
  }

  public void refreshFromSource(
      String variant,
      BigDecimal packageQuantity,
      UUID packageUnitId,
      String imageUrl,
      Instant now) {
    if (!acceptsUpdatesFrom(externalSourceCode) || externalSourceCode == null) {
      throw new IllegalStateException("Only PROVISIONAL external SKUs can be refreshed");
    }
    describe(variant, packageQuantity, packageUnitId, imageUrl, now);
  }

  private static Sku provisional(UUID productId, Instant now) {
    Sku sku = new Sku();
    sku.id = UUID.randomUUID();
    sku.productId = Objects.requireNonNull(productId, "productId is required");
    sku.catalogStatus = CatalogStatus.PROVISIONAL;
    sku.active = true;
    sku.createdAt = now;
    return sku;
  }

  private void describe(
      String variant,
      BigDecimal packageQuantity,
      UUID packageUnitId,
      String imageUrl,
      Instant now) {
    if ((packageQuantity == null) != (packageUnitId == null)) {
      throw new IllegalArgumentException("package quantity and unit go together");
    }
    this.variant = variant;
    this.packageQuantity = packageQuantity;
    this.packageUnitId = packageUnitId;
    this.sellingMode = packageQuantity == null ? SellingMode.UNIT : SellingMode.FIXED_PACKAGE;
    this.imageUrl = imageUrl;
    this.updatedAt = now;
  }
}
