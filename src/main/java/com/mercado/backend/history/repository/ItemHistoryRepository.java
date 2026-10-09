package com.mercado.backend.history.repository;

import com.mercado.backend.common.repository.TextSearch;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Items a user bought before, one row per distinct item with its latest price. An item is its
 * catalog SKU or, for manual lines, its name, brand, variant, and package content.
 */
@Repository
public class ItemHistoryRepository {
  private final JdbcClient jdbc;

  public ItemHistoryRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public List<Row> find(UUID userId, String query, boolean byFrequency, int limit) {
    Map<String, Object> params = new LinkedHashMap<>();
    params.put("userId", userId);
    params.put("limit", limit);
    StringBuilder filter = new StringBuilder();
    String trimmed = query == null ? "" : query.strip();
    if (trimmed.matches("\\d{4,14}")) {
      filter.append(
          " AND EXISTS (SELECT 1 FROM product_identifiers pi WHERE pi.sku_id = pl.sku_id"
              + " AND (pi.value LIKE :code OR pi.normalized_value LIKE :code))");
      params.put("code", trimmed + "%");
    } else {
      List<String> terms = TextSearch.terms(query);
      for (int i = 0; i < terms.size(); i++) {
        String param = "t" + i;
        filter
            .append(" AND (")
            .append(TextSearch.contains("pl.name_snapshot", param))
            .append(" OR ")
            .append(TextSearch.contains("coalesce(pl.brand_snapshot, '')", param))
            .append(')');
        params.put(param, TextSearch.containsPattern(terms.get(i)));
      }
    }
    String order =
        byFrequency
            ? "s.times_purchased DESC, s.last_purchased_at DESC"
            : "s.last_purchased_at DESC";
    String sql =
        """
        WITH lines AS (
          SELECT pl.sku_id, pl.name_snapshot, pl.brand_snapshot, pl.variant_snapshot,
                 pl.package_quantity_snapshot, pl.package_unit_id_snapshot,
                 pl.price_amount, pl.price_basis_unit_id, p.completed_at,
                 COALESCE(pl.sku_id::text,
                          lower(pl.name_snapshot) || '|' || lower(coalesce(pl.brand_snapshot, ''))
                          || '|' || lower(coalesce(pl.variant_snapshot, ''))
                          || '|' || coalesce(pl.package_quantity_snapshot::text, '')
                          || '|' || coalesce(pl.package_unit_id_snapshot::text, '')) AS item_key
            FROM purchase_lines pl
            JOIN purchases p ON p.id = pl.purchase_id
           WHERE p.user_id = :userId %s
        ), latest AS (
          SELECT DISTINCT ON (item_key) * FROM lines ORDER BY item_key, completed_at DESC
        ), stats AS (
          SELECT item_key, count(*) AS times_purchased, max(completed_at) AS last_purchased_at
            FROM lines GROUP BY item_key
        )
        SELECT l.sku_id, l.name_snapshot, l.brand_snapshot, l.variant_snapshot,
               l.package_quantity_snapshot, l.package_unit_id_snapshot,
               l.price_amount, l.price_basis_unit_id, l.completed_at,
               s.times_purchased, s.last_purchased_at
          FROM latest l JOIN stats s USING (item_key)
         ORDER BY %s
         LIMIT :limit
        """
            .formatted(filter, order);
    return jdbc.sql(sql)
        .params(params)
        .query(
            (rs, rowNum) ->
                new Row(
                    rs.getObject("sku_id", UUID.class),
                    rs.getString("name_snapshot"),
                    rs.getString("brand_snapshot"),
                    rs.getString("variant_snapshot"),
                    rs.getBigDecimal("package_quantity_snapshot"),
                    rs.getObject("package_unit_id_snapshot", UUID.class),
                    rs.getBigDecimal("price_amount"),
                    rs.getObject("price_basis_unit_id", UUID.class),
                    rs.getObject("completed_at", OffsetDateTime.class).toInstant(),
                    rs.getLong("times_purchased"),
                    rs.getObject("last_purchased_at", OffsetDateTime.class).toInstant()))
        .list();
  }

  public record Row(
      UUID skuId,
      String name,
      String brand,
      String variant,
      BigDecimal packageQuantity,
      UUID packageUnitId,
      BigDecimal lastPriceAmount,
      UUID lastPriceUnitId,
      Instant lastPriceObservedAt,
      long timesPurchased,
      Instant lastPurchasedAt) {}
}
