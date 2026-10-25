package com.mercado.backend.migrations;

import static org.assertj.core.api.Assertions.assertThat;

import com.mercado.backend.support.IntegrationTestSupport;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.LinkedHashMap;
import java.util.Map;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

/**
 * Upgrades a database that already ran V1–V8 and holds accounts from before names existed, the
 * state of every environment deployed before V9.
 */
class UserProfileMigrationTest extends IntegrationTestSupport {
  @Test
  void v9MovesProfilesIntoUsersAndBackfillsMissingNames() throws SQLException {
    String schema = "upgrade_" + System.nanoTime();
    flyway(schema, "8").migrate();
    try (Connection connection = connect(schema);
        Statement sql = connection.createStatement()) {
      sql.execute(
          """
          INSERT INTO users (id, email, password_hash, created_at) VALUES
            ('a0000000-0000-0000-0000-000000000001', 'maria@example.test', 'hash', now()),
            ('a0000000-0000-0000-0000-000000000002', 'carlos@example.test', 'hash', now()),
            ('a0000000-0000-0000-0000-000000000003', 'legacy.user@example.test', 'hash', now());
          INSERT INTO user_profiles (user_id, name, default_budget_amount, updated_at) VALUES
            ('a0000000-0000-0000-0000-000000000001', '  Maria Clara  Souza ', 150.00, now()),
            ('a0000000-0000-0000-0000-000000000002', 'Carlos', NULL, now());
          """);
    }

    flyway(schema, "latest").migrate();

    try (Connection connection = connect(schema);
        Statement sql = connection.createStatement()) {
      Map<String, String> names = new LinkedHashMap<>();
      try (ResultSet users =
          sql.executeQuery(
              "SELECT email, first_name, last_name, default_budget_amount FROM users ORDER BY email")) {
        while (users.next()) {
          names.put(
              users.getString("email"),
              users.getString("first_name")
                  + "|"
                  + users.getString("last_name")
                  + "|"
                  + users.getBigDecimal("default_budget_amount"));
        }
      }
      assertThat(names)
          .containsExactly(
              Map.entry("carlos@example.test", "Carlos||null"),
              Map.entry("legacy.user@example.test", "legacy.user||null"),
              Map.entry("maria@example.test", "Maria|Clara Souza|150.00"));

      try (ResultSet tables =
          sql.executeQuery(
              "SELECT table_name FROM information_schema.tables WHERE table_schema = '"
                  + schema
                  + "' AND table_name IN ('user_profiles', 'pending_registrations')")) {
        assertThat(tables.next()).isTrue();
        assertThat(tables.getString(1)).isEqualTo("pending_registrations");
        assertThat(tables.next()).as("user_profiles is dropped").isFalse();
      }
    }
  }

  private static Flyway flyway(String schema, String target) {
    return Flyway.configure()
        .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
        .schemas(schema)
        .locations("classpath:db/migration")
        .target(target)
        .load();
  }

  private static Connection connect(String schema) throws SQLException {
    Connection connection =
        DriverManager.getConnection(
            postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
    connection.setSchema(schema);
    return connection;
  }
}
