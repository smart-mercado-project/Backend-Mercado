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

/** Upgrades a database with an active trip to the produce list (V13). */
class ProduceItemsMigrationTest extends IntegrationTestSupport {
  private static final String UNIT = "10000000-0000-0000-0000-000000000007";

  @Test
  void createsTheProduceListAndLinksCartLinesToIt() throws SQLException {
    String schema = "produce_" + System.nanoTime();
    flyway(schema, "11").migrate();
    try (Connection connection = connect(schema);
        Statement sql = connection.createStatement()) {
      sql.execute(
          """
          INSERT INTO users (id, email, password_hash, first_name, last_name, created_at) VALUES
            ('b1000000-0000-0000-0000-000000000001', 'produce@example.test', 'hash', 'P', '', now());
          INSERT INTO shopping_sessions (id, user_id, status, started_at, created_at) VALUES
            ('c1000000-0000-0000-0000-000000000001', 'b1000000-0000-0000-0000-000000000001',
             'ACTIVE', now(), now());
          INSERT INTO products (id, name, created_at, updated_at) VALUES
            ('e1000000-0000-0000-0000-000000000001', 'Café', now(), now());
          INSERT INTO skus (id, product_id, selling_mode, catalog_status, active, created_at,
              updated_at) VALUES
            ('f1000000-0000-0000-0000-000000000001', 'e1000000-0000-0000-0000-000000000001',
             'UNIT', 'CANONICAL', true, now(), now());
          """
              + manualLineBeforeV13());
    }

    flyway(schema, "latest").migrate();

    try (Connection connection = connect(schema);
        Statement sql = connection.createStatement()) {
      try (ResultSet counts =
          sql.executeQuery(
              "SELECT count(*) FILTER (WHERE slug = species), count(*) FROM produce_items")) {
        counts.next();
        assertThat(counts.getInt(1)).as("species").isGreaterThanOrEqualTo(30);
        assertThat(counts.getInt(2)).as("species and varieties").isGreaterThan(counts.getInt(1));
      }
      try (ResultSet mandioca =
          sql.executeQuery(
              "SELECT p.aliases, c.slug, u.code FROM produce_items p "
                  + "JOIN categories c ON c.id = p.category_id "
                  + "JOIN measurement_units u ON u.id = p.default_unit_id "
                  + "WHERE p.slug = 'mandioca'")) {
        mandioca.next();
        assertThat((String[]) mandioca.getArray(1).getArray()).contains("macaxeira", "aipim");
        assertThat(mandioca.getString(2)).isEqualTo("produce-vegetables");
        assertThat(mandioca.getString(3)).isEqualTo("KG");
      }

      sql.execute(produceLine("tomate"));
      try (ResultSet lines = sql.executeQuery("SELECT count(*) FROM cart_items")) {
        lines.next();
        assertThat(lines.getInt(1)).isEqualTo(2);
      }
      assertThatThrownBy(
              () ->
                  sql.execute(
                      "UPDATE cart_items SET sku_id = 'f1000000-0000-0000-0000-000000000001' "
                          + "WHERE id = 'd1000000-0000-0000-0000-000000000002'"))
          .hasMessageContaining("ck_cart_items_sku_or_produce");
      assertThatThrownBy(
              () ->
                  sql.execute(
                      "UPDATE cart_items SET entry_method = 'CAMERA' "
                          + "WHERE id = 'd1000000-0000-0000-0000-000000000001'"))
          .hasMessageContaining("ck_cart_items_entry_method");
    }
  }

  /** A cart line written before V13, without the produce link. */
  private static String manualLineBeforeV13() {
    return """
        INSERT INTO cart_items (id, shopping_session_id, name_snapshot, quantity, quantity_unit_id,
            price_amount, price_basis_quantity, price_basis_unit_id, added_at, updated_at)
        VALUES ('d1000000-0000-0000-0000-000000000001', 'c1000000-0000-0000-0000-000000000001',
            'Arroz', 1, '%s', 22.50, 1, '%s', now(), now());
        """
        .formatted(UNIT, UNIT);
  }

  /** A cart line picked from the produce list. */
  private static String produceLine(String slug) {
    return """
        INSERT INTO cart_items (id, shopping_session_id, produce_item_id, name_snapshot, quantity,
            quantity_unit_id, price_amount, price_basis_quantity, price_basis_unit_id,
            entry_method, added_at, updated_at)
        VALUES ('d1000000-0000-0000-0000-000000000002', 'c1000000-0000-0000-0000-000000000001',
            (SELECT id FROM produce_items WHERE slug = '%s'), 'Tomate', 1, '%s', 7.50, 1, '%s',
            'PRODUCE_LIST', now(), now());
        """
        .formatted(slug, UNIT, UNIT);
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
