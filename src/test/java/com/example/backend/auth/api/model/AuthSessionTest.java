package com.example.backend.auth.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class AuthSessionTest {
  private static final Instant NOW = Instant.parse("2026-01-01T12:00:00Z");

  private final Account account = new Account("user@example.test", "hash");

  @Test
  void isActiveBeforeExpirationWhenNotRevoked() {
    AuthSession session = new AuthSession(account, NOW, NOW.plusSeconds(60));

    assertThat(session.isActiveAt(NOW.plusSeconds(30))).isTrue();
  }

  @Test
  void isNotActiveAtOrAfterExpiration() {
    AuthSession session = new AuthSession(account, NOW, NOW.plusSeconds(60));

    assertThat(session.isActiveAt(NOW.plusSeconds(60))).isFalse();
    assertThat(session.isActiveAt(NOW.plusSeconds(61))).isFalse();
  }

  @Test
  void isNotActiveAfterRevocation() {
    AuthSession session = new AuthSession(account, NOW, NOW.plusSeconds(60));

    session.revoke(NOW.plusSeconds(10));

    assertThat(session.isActiveAt(NOW.plusSeconds(11))).isFalse();
  }

  @Test
  void revokeKeepsTheFirstRevocationTimestamp() {
    AuthSession session = new AuthSession(account, NOW, NOW.plusSeconds(60));

    session.revoke(NOW.plusSeconds(10));
    session.revoke(NOW.plusSeconds(20));

    assertThat(session.getRevokedAt()).isEqualTo(NOW.plusSeconds(10));
  }
}
