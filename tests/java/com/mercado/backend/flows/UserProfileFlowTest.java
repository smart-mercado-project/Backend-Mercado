package com.mercado.backend.flows;

import static org.assertj.core.api.Assertions.assertThat;

import com.mercado.backend.support.IntegrationTestSupport;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;

class UserProfileFlowTest extends IntegrationTestSupport {
  @Test
  void returnsTheNameGivenAtRegistration() {
    TestUser user = registerUser();

    Json profile = get("/api/users/me", user);

    assertThat(profile.status()).isEqualTo(HttpStatus.OK);
    assertThat(profile.string("fullName")).isEqualTo("Test User");
    assertThat(profile.string("email")).isEqualTo(user.email());
    assertThat(profile.body()).doesNotContainKey("defaultBudgetAmount");
  }

  @Test
  void updatesClearsAndKeepsFieldsWithPatchSemantics() {
    TestUser user = registerUser();

    Json updated =
        patch(
            "/api/users/me",
            Map.of("fullName", "Developer User", "defaultBudgetAmount", "200.50"),
            user);
    assertThat(updated.status()).isEqualTo(HttpStatus.OK);
    assertThat(updated.string("fullName")).isEqualTo("Developer User");
    assertThat(updated.string("defaultBudgetAmount")).isEqualTo("200.50");

    assertThat(get("/api/users/me", user).string("updatedAt"))
        .as("timestamps keep the stored precision")
        .isEqualTo(updated.string("updatedAt"));

    Json unchanged = patch("/api/users/me", Map.of(), user);
    assertThat(unchanged.string("fullName")).isEqualTo("Developer User");
    assertThat(unchanged.string("defaultBudgetAmount")).isEqualTo("200.50");

    Json cleared = patchJson("/api/users/me", "{\"defaultBudgetAmount\": null}", user);
    assertThat(cleared.body()).doesNotContainKey("defaultBudgetAmount");
    assertThat(cleared.string("fullName")).isEqualTo("Developer User");

    assertThat(patch("/api/users/me", Map.of("defaultBudgetAmount", "0.00"), user).status())
        .isEqualTo(HttpStatus.OK);
  }

  @Test
  void rejectsInvalidValues() {
    TestUser user = registerUser();

    assertThat(patch("/api/users/me", Map.of("defaultBudgetAmount", "-1.00"), user).code())
        .isEqualTo("VALIDATION_FAILED");
    assertThat(
            patch("/api/users/me", Map.of("defaultBudgetAmount", "1000000000000.00"), user).code())
        .isEqualTo("VALIDATION_FAILED");
    assertThat(patch("/api/users/me", Map.of("fullName", "   "), user).code())
        .isEqualTo("VALIDATION_FAILED");
  }

  @Test
  void requiresAuthenticationAndRejectsPut() {
    assertThat(get("/api/users/me", null).status()).isEqualTo(HttpStatus.UNAUTHORIZED);
    assertThat(
            request(
                    HttpMethod.PUT,
                    "/api/users/me",
                    Map.of("fullName", "X"),
                    registerUser(),
                    Map.class)
                .getStatusCode()
                .value())
        .isEqualTo(HttpStatus.METHOD_NOT_ALLOWED.value());
  }
}
