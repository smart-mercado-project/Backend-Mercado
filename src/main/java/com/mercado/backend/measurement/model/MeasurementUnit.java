package com.mercado.backend.measurement.model;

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
@Table(name = "measurement_units")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MeasurementUnit {
  @Id private UUID id;

  @Column(name = "dimension_id", nullable = false)
  private UUID dimensionId;

  @Column(nullable = false, length = 32)
  private String code;

  @Column(nullable = false, length = 16)
  private String symbol;

  @Column(name = "factor_to_base", nullable = false, precision = 24, scale = 12)
  private BigDecimal factorToBase;

  @Column(name = "is_base", nullable = false)
  private boolean isBase;

  @Column(nullable = false)
  private boolean active;
}
