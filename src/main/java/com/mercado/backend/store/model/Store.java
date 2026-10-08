package com.mercado.backend.store.model;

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
@Table(name = "stores")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Store {
  @Id private UUID id;

  @Column(name = "display_name", length = 160)
  private String displayName;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;
}
