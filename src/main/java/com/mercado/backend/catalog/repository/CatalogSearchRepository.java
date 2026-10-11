package com.mercado.backend.catalog.repository;

import com.mercado.backend.common.repository.TextSearch;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Text search over the local catalog. Every word must match the product name, brand, or SKU
 * variant; a numeric query matches barcodes by prefix instead.
 */
@Repository
public class CatalogSearchRepository {
  private final JdbcClient jdbc;

  public CatalogSearchRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public List<UUID> searchActiveSkuIds(String query, int limit) {
    List<String> terms = TextSearch.terms(query);
    if (terms.isEmpty()) {
      return List.of();
    }
    StringBuilder sql =
        new StringBuilder(
            "SELECT s.id FROM skus s JOIN products p ON p.id = s.product_id WHERE s.active"
                + " AND NOT (s.catalog_status = 'PROVISIONAL' AND s.external_source_code IS NULL)");
    Map<String, Object> params = new LinkedHashMap<>();
    String trimmed = query.strip();
    if (trimmed.matches("\\d{4,14}")) {
      sql.append(
          " AND EXISTS (SELECT 1 FROM product_identifiers pi WHERE pi.sku_id = s.id"
              + " AND (pi.value LIKE :code OR pi.normalized_value LIKE :code))");
      params.put("code", trimmed + "%");
    } else {
      for (int i = 0; i < terms.size(); i++) {
        String param = "t" + i;
        sql.append(" AND (")
            .append(TextSearch.contains("p.name", param))
            .append(" OR ")
            .append(TextSearch.contains("coalesce(p.brand, '')", param))
            .append(" OR ")
            .append(TextSearch.contains("coalesce(s.variant, '')", param))
            .append(')');
        params.put(param, TextSearch.containsPattern(terms.get(i)));
      }
    }
    sql.append(" ORDER BY lower(p.name), s.id LIMIT :limit");
    params.put("limit", limit);
    return jdbc.sql(sql.toString()).params(params).query(UUID.class).list();
  }
}
