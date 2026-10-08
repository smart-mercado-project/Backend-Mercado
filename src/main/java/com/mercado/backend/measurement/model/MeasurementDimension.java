package com.mercado.backend.measurement.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "measurement_dimensions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MeasurementDimension {
  @Id private UUID id;

  @Column(nullable = false, unique = true, length = 32)
  private String code;
}
