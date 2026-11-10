package com.mercado.backend.shopping.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.push.idle-reminder")
public record IdleReminderProperties(Integer hours, String urlTemplate) {
  public static final String DEFAULT_URL_TEMPLATE = "mercado://shopping-sessions/{sessionId}/cart";

  public IdleReminderProperties {
    if (hours == null || hours <= 0) {
      hours = 3;
    }
    if (urlTemplate == null || urlTemplate.isBlank()) {
      urlTemplate = DEFAULT_URL_TEMPLATE;
    }
  }
}
