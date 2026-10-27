package com.mercado.backend.migrations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.mercado.backend.support.IntegrationTestSupport;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

/**
 * Upgrades a database that already ran V1–V10 and holds an active trip, the state of every
 * environment deployed before V11, and checks that the previous version can still write to it.
 */
class CartItemOriginMigrationTest extends IntegrationTestSupport {
  private static final String UNIT = "10000000-0000-0000-0000-000000000007";

  @Test
  void v11MarksExistingLinesAsManualAndKeepsOlderInsertsWorking() throws SQLException {
    String schema = "origin_" + System.nanoTime();
    flyway(schema, "10").migrate();
    try (Connection connection = connect(schema);
        Statement sql = connection.createStatement()) {
      sql.execute(
          """
          INSERT INTO users (id, email, password_hash, first_name, last_name, created_at) VALUES
            ('b0000000-0000-0000-0000-000000000001', 'cart@example.test', 'hash', 'Cart', '', now());
          INSERT INTO shopping_sessions (id, user_id, status, started_at, created_at) VALUES
            ('c0000000-0000-0000-0000-000000000001', 'b0000000-0000-0000-0000-000000000001',
             'ACTIVE', now(), now());
          """
              + insertLine("d0000000-0000-0000-0000-000000000001"));
    }

    flyway(schema, "latest").migrate();

    try (Connection connection = connect(schema);
        Statement sql = connection.createStatement()) {
      sql.execute(insertLine("d0000000-0000-0000-0000-000000000002"));
      try (ResultSet lines =
          sql.executeQuery("SELECT entry_method, price_source FROM cart_items ORDER BY id")) {
        for (int line = 0; line < 2; line++) {
          assertThat(lines.next()).isTrue();
          assertThat(lines.getString("entry_method")).isEqualTo("MANUAL");
          assertThat(lines.getString("price_source")).isEqualTo("MANUAL");
        }
      }
      assertThatThrownBy(
              () ->
                  sql.execute(
                      "UPDATE cart_items SET entry_method = 'CAMERA' "
                          + "WHERE id = 'd0000000-0000-0000-0000-000000000001'"))
          .hasMessageContaining("ck_cart_items_entry_method");
      assertThatThrownBy(
              () ->
                  sql.execute(
                      "UPDATE cart_items SET price_source = 'OCR' "
                          + "WHERE id = 'd0000000-0000-0000-0000-000000000001'"))
          .hasMessageContaining("ck_cart_items_price_source");
    }
  }

  /** A cart line written the way a version without the V11 columns writes it. */
  private static String insertLine(String id) {
    return """
        INSERT INTO cart_items (id, shopping_session_id, name_snapshot, quantity, quantity_unit_id,
            price_amount, price_basis_quantity, price_basis_unit_id, added_at, updated_at)
        VALUES ('%s', 'c0000000-0000-0000-0000-000000000001', 'Tomate', 1, '%s', 7.50, 1, '%s',
            now(), now());
        """
        .formatted(id, UNIT, UNIT);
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
