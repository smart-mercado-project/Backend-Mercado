package com.mercado.backend.catalog.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * The latest answer an external catalog gave for one GTIN. It keeps the raw payload as evidence and
 * lets negative answers be cached.
 */
@Entity
@Table(name = "external_catalog_lookups")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ExternalCatalogLookup {
  @Id private UUID id;

  @Column(name = "source_code", nullable = false, length = 40)
  private String sourceCode;

  @Column(name = "normalized_gtin", nullable = false, length = 14)
  private String normalizedGtin;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  private ExternalCatalogLookupResult result;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(columnDefinition = "jsonb")
  private String payload;

  @Column(name = "source_modified_at")
  private Instant sourceModifiedAt;

  @Column(name = "fetched_at", nullable = false)
  private Instant fetchedAt;

  @Column(name = "sku_id")
  private UUID skuId;

  public static ExternalCatalogLookup record(
      String sourceCode,
      String normalizedGtin,
      ExternalCatalogLookupResult result,
      String payload,
      Instant sourceModifiedAt,
      UUID skuId,
      Instant fetchedAt) {
    ExternalCatalogLookup lookup = new ExternalCatalogLookup();
    lookup.id = UUID.randomUUID();
    lookup.sourceCode = sourceCode;
    lookup.normalizedGtin = normalizedGtin;
    lookup.update(result, payload, sourceModifiedAt, skuId, fetchedAt);
    return lookup;
  }

  public void update(
      ExternalCatalogLookupResult result,
      String payload,
      Instant sourceModifiedAt,
      UUID skuId,
      Instant fetchedAt) {
    if (result == ExternalCatalogLookupResult.FOUND && payload == null) {
      throw new IllegalArgumentException("A FOUND lookup keeps its payload");
    }
    this.result = result;
    this.payload = payload;
    this.sourceModifiedAt = sourceModifiedAt;
    this.skuId = skuId;
    this.fetchedAt = fetchedAt;
  }

  /** True while this answer still means "do not ask this source again". */
  public boolean suppressesRequestAt(Instant now, Duration negativeTtl, Duration errorRetryAfter) {
    return switch (result) {
      case NOT_FOUND -> fetchedAt.plus(negativeTtl).isAfter(now);
      case ERROR -> fetchedAt.plus(errorRetryAfter).isAfter(now);
      case FOUND -> false;
    };
  }
}
