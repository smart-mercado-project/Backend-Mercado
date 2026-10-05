package com.example.backend.task.application;

import com.example.backend.common.application.InvalidOperationException;
import com.example.backend.common.application.ResourceNotFoundException;
import com.example.backend.task.model.Task;
import com.example.backend.task.repository.TaskRepository;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class TaskService {
  private final TaskRepository tasks;

  @Transactional(readOnly = true)
  public List<TaskView> list(UUID ownerId) {
    return tasks.findAllByOwnerIdOrderByCreatedAtDesc(ownerId).stream()
        .map(TaskView::from)
        .toList();
  }

  @Transactional
  public TaskView create(UUID ownerId, CreateTaskCommand command) {
    return TaskView.from(tasks.save(new Task(ownerId, normalizeTitle(command.title()))));
  }

  @Transactional
  public TaskView update(UUID ownerId, UUID id, UpdateTaskCommand command) {
    if (command.title() == null && command.completed() == null) {
      throw new InvalidOperationException(
          "EMPTY_TASK_UPDATE", "Empty task update", "Provide at least one task field to update.");
    }
    Task task = findOwnedTask(ownerId, id);
    task.update(
        command.title() == null ? null : normalizeTitle(command.title()), command.completed());
    return TaskView.from(task);
  }

  @Transactional
  public void delete(UUID ownerId, UUID id) {
    tasks.delete(findOwnedTask(ownerId, id));
  }

  private Task findOwnedTask(UUID ownerId, UUID id) {
    return tasks
        .findByIdAndOwnerId(id, ownerId)
        .orElseThrow(
            () ->
                new ResourceNotFoundException(
                    "TASK_NOT_FOUND",
                    "Task not found",
                    "No task with this id belongs to the current user."));
  }

  private String normalizeTitle(String title) {
    if (title == null || title.isBlank() || title.strip().length() > 160) {
      throw new InvalidOperationException(
          "INVALID_TASK_TITLE",
          "Invalid task title",
          "Task title must contain a non-whitespace character and be at most 160 characters.");
    }
    return title.strip();
  }
}
