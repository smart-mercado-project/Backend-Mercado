package com.mercado.backend.catalog.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "sku_comparison_measures")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SkuComparisonMeasure {
  @Id private UUID id;

  @Column(name = "sku_id", nullable = false)
  private UUID skuId;

  @Column(name = "comparison_group_id", nullable = false)
  private UUID comparisonGroupId;

  @Column(name = "reference_quantity", nullable = false, precision = 18, scale = 6)
  private BigDecimal referenceQuantity;

  @Column(name = "reference_unit_id", nullable = false)
  private UUID referenceUnitId;

  @Column(name = "comparison_quantity", nullable = false, precision = 18, scale = 6)
  private BigDecimal comparisonQuantity;

  @Column(name = "comparison_unit_id", nullable = false)
  private UUID comparisonUnitId;
}
