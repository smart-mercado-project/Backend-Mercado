package com.example.backend.task.model;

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
@Table(name = "tasks")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Task {
  @Id private UUID id;

  @Column(name = "owner_id", nullable = false)
  private UUID ownerId;

  @Column(nullable = false, length = 160)
  private String title;

  @Column(nullable = false)
  private boolean completed;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  public Task(UUID ownerId, String title) {
    this.id = UUID.randomUUID();
    this.ownerId = ownerId;
    this.title = title;
    this.completed = false;
    this.createdAt = Instant.now();
    this.updatedAt = this.createdAt;
  }

  public void update(String title, Boolean completed) {
    if (title != null) this.title = title;
    if (completed != null) this.completed = completed;
    this.updatedAt = Instant.now();
  }
}
