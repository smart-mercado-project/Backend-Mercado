package com.mercado.backend.pricing.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "price_observations")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PriceObservation {
  @Id private UUID id;

  @Column(name = "sku_id", nullable = false)
  private UUID skuId;

  @Column(name = "store_id")
  private UUID storeId;

  @Column(nullable = false, precision = 14, scale = 2)
  private BigDecimal amount;

  @Column(name = "basis_quantity", nullable = false, precision = 18, scale = 6)
  private BigDecimal basisQuantity;

  @Column(name = "basis_unit_id", nullable = false)
  private UUID basisUnitId;

  @Column(name = "observed_at", nullable = false)
  private Instant observedAt;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 24)
  private PriceSource source;

  @Column(name = "created_by_user_id", nullable = false)
  private UUID createdByUserId;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  /** Records the price a shopper typed for a catalog SKU; private to that shopper. */
  public static PriceObservation recordedByShopper(
      UUID skuId,
      UUID storeId,
      BigDecimal amount,
      BigDecimal basisQuantity,
      UUID basisUnitId,
      UUID userId,
      Instant observedAt) {
    return recordedByShopper(
        skuId,
        storeId,
        amount,
        basisQuantity,
        basisUnitId,
        userId,
        observedAt,
        PriceSource.USER_INPUT);
  }

  /**
   * Records a price the shopper confirmed, either typed ({@code USER_INPUT}) or read from a shelf
   * label and then confirmed ({@code OCR_CONFIRMED}).
   */
  public static PriceObservation recordedByShopper(
      UUID skuId,
      UUID storeId,
      BigDecimal amount,
      BigDecimal basisQuantity,
      UUID basisUnitId,
      UUID userId,
      Instant observedAt,
      PriceSource source) {
    PriceObservation observation = new PriceObservation();
    observation.id = UUID.randomUUID();
    observation.skuId = skuId;
    observation.storeId = storeId;
    observation.amount = amount;
    observation.basisQuantity = basisQuantity;
    observation.basisUnitId = basisUnitId;
    observation.source = Objects.requireNonNull(source, "source is required");
    observation.createdByUserId = userId;
    observation.observedAt = observedAt;
    observation.createdAt = observedAt;
    return observation;
  }
}
