package com.mercado.backend.integration.brevo;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.mail.brevo")
public record BrevoProperties(
    String apiKey, String senderEmail, String senderName, String resetUrlPrefix) {
  public BrevoProperties {
    if (senderEmail == null || senderEmail.isBlank()) {
      senderEmail = "no-reply@mercadobackend.app";
    }
    if (senderName == null || senderName.isBlank()) {
      senderName = "Mercadô";
    }
    if (resetUrlPrefix == null || resetUrlPrefix.isBlank()) {
      resetUrlPrefix = "https://mercadobackend.app/reset-password?token=";
    }
  }
}
