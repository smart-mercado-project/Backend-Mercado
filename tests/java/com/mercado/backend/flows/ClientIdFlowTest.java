package com.mercado.backend.flows;

import static org.assertj.core.api.Assertions.assertThat;

import com.mercado.backend.support.IntegrationTestSupport;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * IDs chosen by the client make session start and line creation safe to repeat, which the app's
 * offline queue relies on after a lost response (issue #41).
 */
class ClientIdFlowTest extends IntegrationTestSupport {
  private static final String SESSIONS = "/api/shopping-sessions";

  @Autowired JdbcClient jdbc;

  @Test
  void replayedCartItemReturnsTheSessionWithoutADuplicate() {
    TestUser user = registerUser();
    String items = cartItems(startSession(user, "50.00"));
    Map<String, Object> rice = withId(item("Arroz", "2", "UNIT", "7.49"), UUID.randomUUID());

    Json first = post(items, rice, user);
    Json replay = post(items, rice, user);

    assertThat(first.status()).isEqualTo(HttpStatus.CREATED);
    assertThat(first.string("items.0.id")).isEqualTo(rice.get("id"));
    assertThat(replay.status()).isEqualTo(HttpStatus.OK);
    assertThat(replay.body()).isEqualTo(first.body());
    assertThat(replay.list("items")).hasSize(1);
    assertThat(replay.string("summary.totalAmount")).isEqualTo("14.98");
  }

  @Test
  void replayIgnoresADifferentPayload() {
    TestUser user = registerUser();
    String items = cartItems(startSession(user, null));
    UUID id = UUID.randomUUID();
    post(items, withId(item("Arroz", "2", "UNIT", "7.49"), id), user);

    Json replay = post(items, withId(item("Feijão", "5", "UNIT", "9.99"), id), user);

    assertThat(replay.status()).isEqualTo(HttpStatus.OK);
    assertThat(replay.list("items")).hasSize(1);
    assertThat(replay.string("items.0.name")).isEqualTo("Arroz");
    assertThat(replay.string("summary.totalAmount")).isEqualTo("14.98");
  }

  @Test
  void concurrentReplaysCreateOneLine() throws Exception {
    TestUser user = registerUser();
    String sessionId = startSession(user, null);
    Map<String, Object> rice = withId(item("Arroz", "1", "UNIT", "7.49"), UUID.randomUUID());

    List<HttpStatus> statuses = concurrently(() -> post(cartItems(sessionId), rice, user).status());

    assertThat(statuses).containsOnly(HttpStatus.CREATED, HttpStatus.OK);
    assertThat(statuses).filteredOn(HttpStatus.CREATED::equals).hasSize(1);
    assertThat(cartRows(sessionId)).isEqualTo(1);
  }

  @Test
  void idFromAnotherSessionConflicts() {
    TestUser user = registerUser();
    String first = startSession(user, null);
    UUID id = UUID.randomUUID();
    post(cartItems(first), withId(item("Arroz", "1", "UNIT", "7.49"), id), user);
    post(SESSIONS + "/" + first + "/cancel", null, user);
    String second = startSession(user, null);

    Json conflict = post(cartItems(second), withId(item("Arroz", "1", "UNIT", "7.49"), id), user);

    assertThat(conflict.status()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(conflict.code()).isEqualTo("CLIENT_ID_CONFLICT");
    assertThat(cartRows(second)).isZero();
  }

  @Test
  void idOfAnotherUsersLineConflictsAndLeavesItUntouched() {
    TestUser owner = registerUser();
    TestUser other = registerUser();
    String ownerSession = startSession(owner, null);
    UUID id = UUID.randomUUID();
    Json original =
        post(cartItems(ownerSession), withId(item("Arroz", "1", "UNIT", "7.49"), id), owner);

    Json conflict =
        post(
            cartItems(startSession(other, null)),
            withId(item("Outro", "9", "UNIT", "1.00"), id),
            other);

    assertThat(conflict.status()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(conflict.code()).isEqualTo("CLIENT_ID_CONFLICT");
    assertThat(conflict.body().toString()).doesNotContain(ownerSession);
    assertThat(get(SESSIONS + "/" + ownerSession, owner).body()).isEqualTo(original.body());
  }

  @Test
  void anotherUsersSessionIsNotFound() {
    TestUser owner = registerUser();
    TestUser other = registerUser();
    String sessionId = startSession(owner, null);

    Json response =
        post(
            cartItems(sessionId),
            withId(item("Arroz", "1", "UNIT", "7.49"), UUID.randomUUID()),
            other);

    assertThat(response.status()).isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(response.code()).isEqualTo("SHOPPING_SESSION_NOT_FOUND");
  }

  @Test
  void invalidIdIsRejected() {
    TestUser user = registerUser();
    Map<String, Object> rice = item("Arroz", "1", "UNIT", "7.49");
    rice.put("id", "not-a-uuid");

    Json addition = post(cartItems(startSession(user, null)), rice, user);
    Json start = post(SESSIONS, Map.of("id", "not-a-uuid"), registerUser());

    assertThat(addition.status()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(addition.code()).isEqualTo("MALFORMED_REQUEST");
    assertThat(start.status()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(start.code()).isEqualTo("MALFORMED_REQUEST");
  }

  @Test
  void requiresAuthentication() {
    TestUser user = registerUser();
    String sessionId = startSession(user, null);
    Map<String, Object> rice = withId(item("Arroz", "1", "UNIT", "7.49"), UUID.randomUUID());

    assertThat(post(cartItems(sessionId), rice, null).status()).isEqualTo(HttpStatus.UNAUTHORIZED);
    assertThat(post(SESSIONS, Map.of("id", UUID.randomUUID().toString()), null).status())
        .isEqualTo(HttpStatus.UNAUTHORIZED);
  }

  @Test
  void withoutIdTheServerGeneratesOneEveryTime() {
    TestUser user = registerUser();
    String items = cartItems(startSession(user, null));

    Json first = post(items, item("Arroz", "1", "UNIT", "7.49"), user);
    Json second = post(items, item("Arroz", "1", "UNIT", "7.49"), user);

    assertThat(first.status()).isEqualTo(HttpStatus.CREATED);
    assertThat(second.status()).isEqualTo(HttpStatus.CREATED);
    assertThat(second.list("items")).hasSize(2);
  }

  @Test
  void replayAfterCompletionReturnsTheSession() {
    TestUser user = registerUser();
    String sessionId = startSession(user, null);
    Map<String, Object> rice = withId(item("Arroz", "1", "UNIT", "7.49"), UUID.randomUUID());
    post(cartItems(sessionId), rice, user);
    assertThat(post(SESSIONS + "/" + sessionId + "/complete", null, user).status())
        .isEqualTo(HttpStatus.CREATED);

    Json replay = post(cartItems(sessionId), rice, user);
    Json fresh =
        post(
            cartItems(sessionId),
            withId(item("Feijão", "1", "UNIT", "8.00"), UUID.randomUUID()),
            user);

    assertThat(replay.status()).isEqualTo(HttpStatus.OK);
    assertThat(replay.string("status")).isEqualTo("COMPLETED");
    assertThat(fresh.status()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(fresh.code()).isEqualTo("SHOPPING_SESSION_NOT_ACTIVE");
    assertThat(cartRows(sessionId)).isEqualTo(1);
  }

  @Test
  void skippedChecklistLineCreatesNothingAndCanBeResent() {
    TestUser user = registerUser();
    Json session = post(SESSIONS, Map.of("shoppingListId", listWith(user, "Leite")), user);
    String sessionId = session.string("id");
    String entryId = session.string("checklist.0.id");
    patch(
        SESSIONS + "/" + sessionId + "/checklist-items/" + entryId,
        Map.of("status", "SKIPPED"),
        user);
    UUID id = UUID.randomUUID();
    Map<String, Object> linked = withId(item("Leite", "1", "L", "5.00"), id);
    linked.put("sessionListItemId", entryId);

    Json refused = post(cartItems(sessionId), linked, user);
    Json resent = post(cartItems(sessionId), withId(item("Leite", "1", "L", "5.00"), id), user);

    assertThat(refused.status()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(refused.code()).isEqualTo("CHECKLIST_ITEM_SKIPPED");
    assertThat(resent.status()).isEqualTo(HttpStatus.CREATED);
    assertThat(resent.string("items.0.id")).isEqualTo(id.toString());
    assertThat(cartRows(sessionId)).isEqualTo(1);
  }

  @Test
  void replayedStartReturnsTheOpenSession() {
    TestUser user = registerUser();
    Map<String, Object> body = Map.of("id", UUID.randomUUID().toString(), "budgetAmount", "80.00");

    ResponseEntity<Map> first = request(HttpMethod.POST, SESSIONS, body, user, Map.class);
    Json replay = post(SESSIONS, Map.of("id", body.get("id"), "budgetAmount", "10.00"), user);

    assertThat(first.getStatusCode().value()).isEqualTo(201);
    assertThat(first.getHeaders().getLocation()).hasToString(SESSIONS + "/" + body.get("id"));
    assertThat(replay.status()).isEqualTo(HttpStatus.OK);
    assertThat(replay.body()).isEqualTo(first.getBody());
    assertThat(replay.string("budgetAmount")).isEqualTo("80.00");
  }

  @Test
  void replayedStartReturnsAnEndedSession() {
    TestUser user = registerUser();
    UUID id = UUID.randomUUID();
    post(SESSIONS, Map.of("id", id.toString()), user);
    post(SESSIONS + "/" + id + "/cancel", null, user);
    String current = startSession(user, null);

    Json replay = post(SESSIONS, Map.of("id", id.toString()), user);

    assertThat(replay.status()).isEqualTo(HttpStatus.OK);
    assertThat(replay.string("id")).isEqualTo(id.toString());
    assertThat(replay.string("status")).isEqualTo("CANCELLED");
    assertThat(get(SESSIONS + "/active", user).string("id")).isEqualTo(current);
  }

  @Test
  void replayedStartDoesNotCopyTheChecklistAgain() {
    TestUser user = registerUser();
    Map<String, Object> body =
        Map.of(
            "id", UUID.randomUUID().toString(), "shoppingListId", listWith(user, "Leite", "Pão"));

    post(SESSIONS, body, user);
    Json replay = post(SESSIONS, body, user);

    assertThat(replay.status()).isEqualTo(HttpStatus.OK);
    assertThat(replay.list("checklist")).hasSize(2);
    assertThat(checklistRows(replay.string("id"))).isEqualTo(2);
  }

  @Test
  void anotherUsersSessionIdConflictsOnStart() {
    TestUser owner = registerUser();
    TestUser other = registerUser();
    String ownerSession = startSession(owner, "40.00");
    Json before = get(SESSIONS + "/" + ownerSession, owner);

    Json conflict = post(SESSIONS, Map.of("id", ownerSession, "budgetAmount", "1.00"), other);

    assertThat(conflict.status()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(conflict.code()).isEqualTo("CLIENT_ID_CONFLICT");
    assertThat(get(SESSIONS + "/" + ownerSession, owner).body()).isEqualTo(before.body());
    assertThat(get(SESSIONS + "/active", other).status()).isEqualTo(HttpStatus.NOT_FOUND);
  }

  @Test
  void concurrentStartReplaysCreateOneSession() throws Exception {
    TestUser user = registerUser();
    Map<String, Object> body =
        Map.of(
            "id", UUID.randomUUID().toString(), "shoppingListId", listWith(user, "Leite", "Pão"));

    List<HttpStatus> statuses = concurrently(() -> post(SESSIONS, body, user).status());

    assertThat(statuses).containsOnly(HttpStatus.CREATED, HttpStatus.OK);
    assertThat(statuses).filteredOn(HttpStatus.CREATED::equals).hasSize(1);
    assertThat(checklistRows((String) body.get("id"))).isEqualTo(2);
  }

  @Test
  void anActiveSessionStillBlocksANewStart() {
    TestUser user = registerUser();
    startSession(user, null);

    Json withoutId = post(SESSIONS, Map.of(), user);
    Json withNewId = post(SESSIONS, Map.of("id", UUID.randomUUID().toString()), user);

    assertThat(withoutId.code()).isEqualTo("ACTIVE_SHOPPING_SESSION_EXISTS");
    assertThat(withNewId.code()).isEqualTo("ACTIVE_SHOPPING_SESSION_EXISTS");
  }

  private static String cartItems(String sessionId) {
    return SESSIONS + "/" + sessionId + "/cart-items";
  }

  private static Map<String, Object> withId(Map<String, Object> body, UUID id) {
    Map<String, Object> copy = new HashMap<>(body);
    copy.put("id", id.toString());
    return copy;
  }

  private String listWith(TestUser user, String... names) {
    String listId = post("/api/shopping-lists", Map.of("name", "Feira"), user).string("id");
    for (String name : names) {
      post("/api/shopping-lists/" + listId + "/items", Map.of("name", name), user);
    }
    return listId;
  }

  private long cartRows(String sessionId) {
    return jdbc.sql("SELECT count(*) FROM cart_items WHERE shopping_session_id = :id")
        .param("id", UUID.fromString(sessionId))
        .query(Long.class)
        .single();
  }

  private long checklistRows(String sessionId) {
    return jdbc.sql("SELECT count(*) FROM session_list_items WHERE shopping_session_id = :id")
        .param("id", UUID.fromString(sessionId))
        .query(Long.class)
        .single();
  }

  private static List<HttpStatus> concurrently(Callable<HttpStatus> call) throws Exception {
    ExecutorService pool = Executors.newFixedThreadPool(6);
    try {
      List<Callable<HttpStatus>> calls = new ArrayList<>();
      for (int i = 0; i < 6; i++) {
        calls.add(call);
      }
      List<HttpStatus> statuses = new ArrayList<>();
      for (Future<HttpStatus> result : pool.invokeAll(calls)) {
        statuses.add(result.get());
      }
      return statuses;
    } finally {
      pool.shutdownNow();
    }
  }
}
