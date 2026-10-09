package com.mercado.backend.catalog.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** An external catalog registered by a provider adapter, with the attribution its data requires. */
@Entity
@Table(name = "external_catalog_sources")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ExternalCatalogSource {
  @Id
  @Column(length = 40)
  private String code;

  @Column(name = "display_name", nullable = false, length = 120)
  private String displayName;

  @Column(name = "license_name", length = 120)
  private String licenseName;

  @Column(name = "license_url", columnDefinition = "text")
  private String licenseUrl;

  @Column(name = "attribution_url", columnDefinition = "text")
  private String attributionUrl;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  public static ExternalCatalogSource register(
      String code,
      String displayName,
      String licenseName,
      String licenseUrl,
      String attributionUrl,
      Instant now) {
    ExternalCatalogSource source = new ExternalCatalogSource();
    source.code = code;
    source.createdAt = now;
    source.update(displayName, licenseName, licenseUrl, attributionUrl, now);
    return source;
  }

  public void update(
      String displayName,
      String licenseName,
      String licenseUrl,
      String attributionUrl,
      Instant now) {
    this.displayName = displayName;
    this.licenseName = licenseName;
    this.licenseUrl = licenseUrl;
    this.attributionUrl = attributionUrl;
    this.updatedAt = now;
  }
}
