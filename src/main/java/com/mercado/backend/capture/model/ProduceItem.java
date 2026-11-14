package com.mercado.backend.capture.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * A loose fruit or vegetable the shopper can name in the cart: a species ({@code slug} equals
 * {@code species}) or one of its varieties. It is reference data, not a catalog SKU.
 */
@Entity
@Table(name = "produce_items")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProduceItem {
  @Id private UUID id;

  @Column(nullable = false, length = 60)
  private String slug;

  @Column(nullable = false, length = 120)
  private String name;

  @Column(nullable = false, length = 60)
  private String species;

  @Column(name = "category_id", nullable = false)
  private UUID categoryId;

  @Column(name = "default_unit_id", nullable = false)
  private UUID defaultUnitId;

  /** Regional synonyms, lowercase and accent-free, such as "macaxeira" for mandioca. */
  @JdbcTypeCode(SqlTypes.ARRAY)
  @Column(nullable = false, columnDefinition = "text[]")
  private List<String> aliases;

  @Column(name = "sort_order", nullable = false)
  private int sortOrder;

  @Column(nullable = false)
  private boolean active;

  public boolean isSpecies() {
    return slug.equals(species);
  }
}
