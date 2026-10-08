package com.mercado.backend.catalog.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "comparison_groups")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ComparisonGroup {
  @Id private UUID id;

  @Column(nullable = false, length = 160)
  private String name;

  @Column(name = "comparison_unit_id", nullable = false)
  private UUID comparisonUnitId;

  @Column(nullable = false)
  private boolean active = true;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;
}
