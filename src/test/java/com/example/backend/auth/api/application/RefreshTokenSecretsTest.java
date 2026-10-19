package com.example.backend.auth.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class RefreshTokenSecretsTest {
  @Test
  void generateReturnsUrlSafeTokensWithoutPadding() {
    String token = RefreshTokenSecrets.generate();

    // 32 random bytes encoded as unpadded Base64 take 43 characters.
    assertThat(token).hasSize(43).matches("[A-Za-z0-9_-]+");
  }

  @Test
  void generateDoesNotRepeatValues() {
    Set<String> tokens = new HashSet<>();
    for (int i = 0; i < 1_000; i++) {
      tokens.add(RefreshTokenSecrets.generate());
    }

    assertThat(tokens).hasSize(1_000);
  }

  @Test
  void hashMatchesKnownSha256Vector() {
    assertThat(RefreshTokenSecrets.hash("abc"))
        .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
  }

  @Test
  void hashIsDeterministicAndFitsTheDatabaseColumn() {
    String first = RefreshTokenSecrets.hash("same-token");
    String second = RefreshTokenSecrets.hash("same-token");

    assertThat(first).isEqualTo(second).hasSize(64).matches("[0-9a-f]+");
    assertThat(RefreshTokenSecrets.hash("other-token")).isNotEqualTo(first);
  }
}
