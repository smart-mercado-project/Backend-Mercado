package com.mercado.backend.notification.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "push_devices")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PushDevice {
  @Id private UUID id;

  @Column(name = "user_id", nullable = false)
  private UUID userId;

  @Column(name = "token", nullable = false, unique = true, length = 512)
  private String token;

  @Enumerated(EnumType.STRING)
  @Column(name = "platform", nullable = false, length = 20)
  private PushPlatform platform;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @Column(name = "last_seen_at", nullable = false)
  private Instant lastSeenAt;

  public PushDevice(UUID userId, String token, PushPlatform platform, Instant now) {
    this.id = UUID.randomUUID();
    this.userId = userId;
    this.token = token;
    this.platform = platform;
    this.createdAt = now;
    this.lastSeenAt = now;
  }

  /** The same token registered again: refreshes it, and moves it if the device changed account. */
  public void refresh(UUID userId, PushPlatform platform, Instant now) {
    this.userId = userId;
    this.platform = platform;
    this.lastSeenAt = now;
  }
}
