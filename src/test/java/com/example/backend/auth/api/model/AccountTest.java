package com.example.backend.auth.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class AccountTest {
  @Test
  void normalizeEmailTrimsAndLowercases() {
    assertThat(Account.normalizeEmail("  User@Example.COM ")).isEqualTo("user@example.com");
  }

  @Test
  void constructorStoresNormalizedEmailAndGeneratesId() {
    Account account = new Account(" Maria@Mercado.Test ", "hash");

    assertThat(account.getEmail()).isEqualTo("maria@mercado.test");
    assertThat(account.getPasswordHash()).isEqualTo("hash");
    assertThat(account.getId()).isNotNull();
    assertThat(account.getCreatedAt()).isNotNull();
  }
}
