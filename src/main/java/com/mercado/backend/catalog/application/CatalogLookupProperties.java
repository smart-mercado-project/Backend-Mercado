package com.mercado.backend.catalog.application;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * How long external answers suppress new requests: a NOT_FOUND for {@code negativeTtl}, an ERROR
 * for {@code errorRetryAfter}.
 */
@ConfigurationProperties("app.catalog.lookup")
public record CatalogLookupProperties(
    @DefaultValue("P7D") Duration negativeTtl, @DefaultValue("PT1H") Duration errorRetryAfter) {}
