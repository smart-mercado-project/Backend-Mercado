package com.example.backend.task.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

public final class TaskDtos {
  private TaskDtos() {}

  public record CreateTaskRequest(@NotBlank @Size(max = 160) String title) {}

  public record UpdateTaskRequest(@Size(min = 1, max = 160) String title, Boolean completed) {}

  public record TaskResponse(
      UUID id, String title, boolean completed, Instant createdAt, Instant updatedAt) {}
}
