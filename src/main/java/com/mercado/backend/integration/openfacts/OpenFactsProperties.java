package com.mercado.backend.integration.openfacts;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Open Facts adapter settings. Databases are asked at once; in the listed order, the first match
 * wins. {@code timeout} bounds the whole lookup, all databases together. Open Facts asks every
 * client to identify itself with {@code AppName/Version (contact email)}.
 */
@Validated
@ConfigurationProperties("app.catalog.open-facts")
public record OpenFactsProperties(
    @NotBlank String userAgent,
    @DefaultValue("2s") Duration timeout,
    @NotEmpty List<@Valid Database> databases,
    @DefaultValue Import importer) {

  public record Database(
      @NotBlank String code,
      @NotBlank String displayName,
      @NotBlank String baseUrl,
      String username,
      String password) {

    boolean hasBasicAuth() {
      return username != null && !username.isBlank();
    }
  }

  /** Bulk import of a JSONL dump; used only with the {@code import} profile. */
  public record Import(String file, @NotNull @DefaultValue("en:brazil") String countryTag) {}
}
