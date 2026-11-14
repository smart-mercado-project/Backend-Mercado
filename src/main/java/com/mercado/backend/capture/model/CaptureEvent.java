package com.mercado.backend.capture.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * What the produce model suggested for one photo and the produce item the shopper confirmed. It
 * holds no user, cart line or photo, and only the day it was recorded.
 */
@Entity
@Table(name = "capture_events")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CaptureEvent {
  @Id private UUID id;

  @Column(name = "model_version", nullable = false, length = 40)
  private String modelVersion;

  /** The model's top label: a species, or {@code other} for "not found". */
  @Column(name = "suggested_label", nullable = false, length = 60)
  private String suggestedLabel;

  /** The model's probability for {@code suggestedLabel}, from 0 to 1. */
  @Column(nullable = false, precision = 5, scale = 4)
  private BigDecimal confidence;

  @Column(name = "chosen_produce_item_id")
  private UUID chosenProduceItemId;

  @Column(name = "recorded_on", nullable = false)
  private LocalDate recordedOn;

  public static CaptureEvent record(
      String modelVersion,
      String suggestedLabel,
      BigDecimal confidence,
      UUID chosenProduceItemId,
      LocalDate recordedOn) {
    if (modelVersion == null || suggestedLabel == null || recordedOn == null) {
      throw new IllegalArgumentException("model version, label and day are required");
    }
    if (confidence == null || confidence.signum() < 0 || confidence.compareTo(BigDecimal.ONE) > 0) {
      throw new IllegalArgumentException("confidence must be between 0 and 1");
    }
    CaptureEvent event = new CaptureEvent();
    event.id = UUID.randomUUID();
    event.modelVersion = modelVersion;
    event.suggestedLabel = suggestedLabel;
    event.confidence = confidence.setScale(4, RoundingMode.HALF_UP);
    event.chosenProduceItemId = chosenProduceItemId;
    event.recordedOn = recordedOn;
    return event;
  }
}
