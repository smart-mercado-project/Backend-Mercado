package com.mercado.backend.flows;

import static org.assertj.core.api.Assertions.assertThat;

import com.mercado.backend.support.IntegrationTestSupport;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** Container-7: choosing the other option replaces the cart line and can be undone. */
class SubstitutionFlowTest extends IntegrationTestSupport {
  @Test
  void replacesALineAndRevertsIt() {
    TestUser user = registerUser();
    String sessionId = startSession(user, "200.50");
    String base = "/api/shopping-sessions/" + sessionId;
    String sourceId =
        post(base + "/cart-items", packaged("Café", "Melitta", "500", "G", "4", "14.50"), user)
            .string("items.0.id");

    Json substituted =
        post(
            base + "/cart-items/" + sourceId + "/substitutions",
            Map.of("replacement", packaged("Café", "Pilão", "500", "G", "4", "13.90")),
            user);

    assertThat(substituted.status()).isEqualTo(HttpStatus.CREATED);
    assertThat(substituted.list("items")).hasSize(1);
    assertThat(substituted.string("items.0.brand")).isEqualTo("Pilão");
    assertThat(substituted.string("summary.totalAmount")).isEqualTo("55.60");
    assertThat(substituted.string("substitutions.0.sourceItemId")).isEqualTo(sourceId);
    assertThat(substituted.string("substitutions.0.originalTotalAmount")).isEqualTo("58.00");
    assertThat(substituted.string("substitutions.0.estimatedSavingsAmount")).isEqualTo("2.40");
    String substitutionId = substituted.string("substitutions.0.id");

    Json reverted = post(base + "/substitutions/" + substitutionId + "/revert", null, user);
    assertThat(reverted.status()).isEqualTo(HttpStatus.OK);
    assertThat(reverted.string("items.0.id")).isEqualTo(sourceId);
    assertThat(reverted.string("summary.totalAmount")).isEqualTo("58.00");
    assertThat(reverted.list("substitutions")).isEmpty();
    assertThat(post(base + "/substitutions/" + substitutionId + "/revert", null, user).code())
        .isEqualTo("SUBSTITUTION_NOT_REVERTIBLE");
  }

  @Test
  void onlyTheLatestOfChainedSubstitutionsCanBeReverted() {
    TestUser user = registerUser();
    String base = "/api/shopping-sessions/" + startSession(user, null);
    String first =
        post(base + "/cart-items", item("Arroz A", "1", "UNIT", "8.00"), user).string("items.0.id");
    Json once =
        post(
            base + "/cart-items/" + first + "/substitutions",
            Map.of("replacement", item("Arroz B", "1", "UNIT", "9.00")),
            user);
    assertThat(once.string("substitutions.0.estimatedSavingsAmount"))
        .as("a more expensive choice is not negative savings")
        .isEqualTo("0.00");
    String secondItem = once.string("items.0.id");
    String firstSubstitution = once.string("substitutions.0.id");
    post(
        base + "/cart-items/" + secondItem + "/substitutions",
        Map.of("replacement", item("Arroz C", "1", "UNIT", "7.00")),
        user);

    assertThat(post(base + "/substitutions/" + firstSubstitution + "/revert", null, user).code())
        .isEqualTo("SUBSTITUTION_NOT_REVERTIBLE");
  }
}
