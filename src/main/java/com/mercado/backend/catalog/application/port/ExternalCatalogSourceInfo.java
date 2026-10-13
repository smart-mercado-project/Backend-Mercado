package com.mercado.backend.catalog.application.port;

/** Attribution data for one external source, stored so it outlives the adapter that supplied it. */
public record ExternalCatalogSourceInfo(
    String code,
    String displayName,
    String licenseName,
    String licenseUrl,
    String attributionUrl) {}
