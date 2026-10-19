package com.example.backend.task.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class TaskTest {
  private final UUID ownerId = UUID.randomUUID();

  @Test
  void newTaskStartsIncompleteWithMatchingTimestamps() {
    Task task = new Task(ownerId, "Comprar leite");

    assertThat(task.getId()).isNotNull();
    assertThat(task.getOwnerId()).isEqualTo(ownerId);
    assertThat(task.getTitle()).isEqualTo("Comprar leite");
    assertThat(task.isCompleted()).isFalse();
    assertThat(task.getUpdatedAt()).isEqualTo(task.getCreatedAt());
  }

  @Test
  void updateChangesOnlyTheProvidedFields() {
    Task task = new Task(ownerId, "Comprar leite");

    task.update(null, true);
    assertThat(task.getTitle()).isEqualTo("Comprar leite");
    assertThat(task.isCompleted()).isTrue();

    task.update("Comprar pão", null);
    assertThat(task.getTitle()).isEqualTo("Comprar pão");
    assertThat(task.isCompleted()).isTrue();
  }

  @Test
  void updateRefreshesTheUpdatedAtTimestamp() {
    Task task = new Task(ownerId, "Comprar leite");

    task.update("Comprar pão", null);

    assertThat(task.getUpdatedAt()).isAfterOrEqualTo(task.getCreatedAt());
  }
}
