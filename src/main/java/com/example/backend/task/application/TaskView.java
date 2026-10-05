package com.example.backend.task.application;

import com.example.backend.task.model.Task;
import java.time.Instant;
import java.util.UUID;

public record TaskView(
    UUID id, String title, boolean completed, Instant createdAt, Instant updatedAt) {
  static TaskView from(Task task) {
    return new TaskView(
        task.getId(),
        task.getTitle(),
        task.isCompleted(),
        task.getCreatedAt(),
        task.getUpdatedAt());
  }
}
