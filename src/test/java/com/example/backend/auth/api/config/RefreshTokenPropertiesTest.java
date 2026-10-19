package com.example.backend.auth.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class RefreshTokenPropertiesTest {
  @Test
  void acceptsPositiveSessionLifetimeAndZeroRetention() {
    RefreshTokenProperties properties = new RefreshTokenProperties(3600, 0);

    assertThat(properties.sessionTtlSeconds()).isEqualTo(3600);
    assertThat(properties.cleanupRetentionSeconds()).isZero();
  }

  @Test
  void rejectsNonPositiveSessionLifetime() {
    assertThatThrownBy(() -> new RefreshTokenProperties(0, 10))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new RefreshTokenProperties(-1, 10))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void rejectsNegativeCleanupRetention() {
    assertThatThrownBy(() -> new RefreshTokenProperties(3600, -1))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
