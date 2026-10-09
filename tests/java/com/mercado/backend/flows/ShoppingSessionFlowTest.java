package com.mercado.backend.flows;

import static org.assertj.core.api.Assertions.assertThat;

import com.mercado.backend.support.IntegrationTestSupport;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** Container: "Nova compra" and the purchase tab, which decides between setup and cart. */
class ShoppingSessionFlowTest extends IntegrationTestSupport {
  @Test
  void startsWithBudgetAndExposesTheActiveSession() {
    TestUser user = registerUser();
    assertThat(get("/api/shopping-sessions/active", user).code())
        .isEqualTo("NO_ACTIVE_SHOPPING_SESSION");

    Json started = post("/api/shopping-sessions", Map.of("budgetAmount", "200.50"), user);

    assertThat(started.status()).isEqualTo(HttpStatus.CREATED);
    assertThat(started.string("status")).isEqualTo("ACTIVE");
    assertThat(started.string("currency")).isEqualTo("BRL");
    assertThat(started.string("budgetAmount")).isEqualTo("200.50");
    assertThat(started.list("items")).isEmpty();
    assertThat(started.at("summary"))
        .isEqualTo(
            Map.of(
                "itemCount",
                0,
                "totalAmount",
                "0.00",
                "remainingAmount",
                "200.50",
                "budgetUsedPercent",
                0,
                "overBudget",
                false));
    assertThat(started.body()).doesNotContainKeys("shoppingList", "checklist");

    Json active = get("/api/shopping-sessions/active", user);
    assertThat(active.status()).isEqualTo(HttpStatus.OK);
    assertThat(active.string("id")).isEqualTo(started.string("id"));
  }

  @Test
  void budgetIsOptional() {
    TestUser user = registerUser();
    Json started = post("/api/shopping-sessions", Map.of(), user);

    assertThat(started.status()).isEqualTo(HttpStatus.CREATED);
    assertThat(started.body()).doesNotContainKey("budgetAmount");
    assertThat(started.map("summary")).doesNotContainKeys("remainingAmount", "budgetUsedPercent");
  }

  @Test
  void rejectsInvalidBudgetsAndListsBeforeTheyExist() {
    TestUser user = registerUser();

    assertThat(post("/api/shopping-sessions", Map.of("budgetAmount", "-1.00"), user).code())
        .isEqualTo("VALIDATION_FAILED");
    assertThat(post("/api/shopping-sessions", Map.of("budgetAmount", "10.005"), user).code())
        .isEqualTo("VALIDATION_FAILED");
    assertThat(post("/api/shopping-sessions", Map.of("budgetAmount", "abc"), user).code())
        .isEqualTo("MALFORMED_REQUEST");
    Json withList =
        post(
            "/api/shopping-sessions", Map.of("shoppingListId", UUID.randomUUID().toString()), user);
    assertThat(withList.status()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(withList.code()).isEqualTo("SHOPPING_LISTS_NOT_SUPPORTED");
  }

  @Test
  void onlyOneActiveSessionPerUser() {
    TestUser user = registerUser();
    startSession(user, null);

    Json second = post("/api/shopping-sessions", Map.of(), user);

    assertThat(second.status()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(second.code()).isEqualTo("ACTIVE_SHOPPING_SESSION_EXISTS");
  }

  @Test
  void changesOrRemovesTheBudget() {
    TestUser user = registerUser();
    String id = startSession(user, "100.00");

    assertThat(
            patch("/api/shopping-sessions/" + id, Map.of("budgetAmount", "250.00"), user)
                .string("budgetAmount"))
        .isEqualTo("250.00");
    assertThat(patch("/api/shopping-sessions/" + id, Map.of(), user).string("budgetAmount"))
        .as("absent field leaves the budget unchanged")
        .isEqualTo("250.00");
    assertThat(patchJson("/api/shopping-sessions/" + id, "{\"budgetAmount\": null}", user).body())
        .doesNotContainKey("budgetAmount");
  }

  @Test
  void cancellingEndsTheTripAndAllowsANewOne() {
    TestUser user = registerUser();
    String id = startSession(user, null);

    Json cancelled = post("/api/shopping-sessions/" + id + "/cancel", null, user);
    assertThat(cancelled.status()).isEqualTo(HttpStatus.OK);
    assertThat(cancelled.string("status")).isEqualTo("CANCELLED");

    assertThat(post("/api/shopping-sessions/" + id + "/cancel", null, user).code())
        .isEqualTo("SHOPPING_SESSION_NOT_ACTIVE");
    assertThat(patch("/api/shopping-sessions/" + id, Map.of("budgetAmount", "1.00"), user).status())
        .isEqualTo(HttpStatus.CONFLICT);
    assertThat(get("/api/shopping-sessions/active", user).status()).isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(get("/api/shopping-sessions/" + id, user).string("status")).isEqualTo("CANCELLED");
    startSession(user, null);
  }

  @Test
  void anotherUsersSessionIsInvisible() {
    TestUser owner = registerUser();
    TestUser other = registerUser();
    String id = startSession(owner, "50.00");

    assertThat(get("/api/shopping-sessions/" + id, other).code())
        .isEqualTo("SHOPPING_SESSION_NOT_FOUND");
    assertThat(post("/api/shopping-sessions/" + id + "/cancel", null, other).status())
        .isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(get("/api/shopping-sessions/" + UUID.randomUUID(), owner).status())
        .isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(get("/api/shopping-sessions/not-a-uuid", owner).code())
        .isEqualTo("MALFORMED_REQUEST");
  }

  @Test
  void requiresAuthentication() {
    assertThat(post("/api/shopping-sessions", Map.of(), null).status())
        .isEqualTo(HttpStatus.UNAUTHORIZED);
    assertThat(get("/api/shopping-sessions/active", null).status())
        .isEqualTo(HttpStatus.UNAUTHORIZED);
  }
}
