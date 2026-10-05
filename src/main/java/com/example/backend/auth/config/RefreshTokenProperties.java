package com.example.backend.auth.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.security.refresh-token")
public record RefreshTokenProperties(long sessionTtlSeconds, long cleanupRetentionSeconds) {
  public RefreshTokenProperties {
    if (sessionTtlSeconds <= 0) {
      throw new IllegalArgumentException("Refresh session lifetime must be positive");
    }
    if (cleanupRetentionSeconds < 0) {
      throw new IllegalArgumentException("Refresh token cleanup retention cannot be negative");
    }
  }
}
