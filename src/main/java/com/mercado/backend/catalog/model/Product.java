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
@Table(name = "products")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Product {
  @Id private UUID id;

  @Column(nullable = false, length = 200)
  private String name;

  @Column(length = 120)
  private String brand;

  @Column(name = "category_id")
  private UUID categoryId;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  public static Product create(String name, String brand, UUID categoryId, Instant now) {
    Product product = new Product();
    product.id = UUID.randomUUID();
    product.createdAt = now;
    product.describe(name, brand, categoryId, now);
    return product;
  }

  public void describe(String name, String brand, UUID categoryId, Instant now) {
    if (name == null || name.isBlank() || name.length() > 200) {
      throw new IllegalArgumentException("product name is required and has at most 200 characters");
    }
    this.name = name;
    this.brand = brand;
    this.categoryId = categoryId;
    this.updatedAt = now;
  }
}
