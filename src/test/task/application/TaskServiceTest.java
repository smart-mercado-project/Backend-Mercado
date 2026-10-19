package com.example.backend.task.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.example.backend.common.application.InvalidOperationException;
import com.example.backend.common.application.ResourceNotFoundException;
import com.example.backend.task.model.Task;
import com.example.backend.task.repository.TaskRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TaskServiceTest {
  private final UUID ownerId = UUID.randomUUID();

  @Mock TaskRepository tasks;

  private TaskService service;

  @BeforeEach
  void setUp() {
    service = new TaskService(tasks);
  }

  @Test
  void listReturnsTheOwnersTasksInRepositoryOrder() {
    when(tasks.findAllByOwnerIdOrderByCreatedAtDesc(ownerId))
        .thenReturn(List.of(new Task(ownerId, "Segunda"), new Task(ownerId, "Primeira")));

    List<TaskView> views = service.list(ownerId);

    assertThat(views).extracting(TaskView::title).containsExactly("Segunda", "Primeira");
  }

  @Test
  void createStripsTheTitleAndAssignsTheOwner() {
    when(tasks.save(any(Task.class))).thenAnswer(invocation -> invocation.getArgument(0));

    TaskView view = service.create(ownerId, new CreateTaskCommand("  Comprar leite  "));

    ArgumentCaptor<Task> saved = ArgumentCaptor.forClass(Task.class);
    verify(tasks).save(saved.capture());
    assertThat(saved.getValue().getOwnerId()).isEqualTo(ownerId);
    assertThat(saved.getValue().getTitle()).isEqualTo("Comprar leite");
    assertThat(view.title()).isEqualTo("Comprar leite");
    assertThat(view.completed()).isFalse();
  }

  @Test
  void createAcceptsATitleWithExactlyTheMaximumLength() {
    when(tasks.save(any(Task.class))).thenAnswer(invocation -> invocation.getArgument(0));
    String title = "a".repeat(160);

    TaskView view = service.create(ownerId, new CreateTaskCommand("  " + title + "  "));

    assertThat(view.title()).isEqualTo(title);
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {" ", "   ", "\t\n"})
  void createRejectsBlankTitles(String title) {
    assertThatThrownBy(() -> service.create(ownerId, new CreateTaskCommand(title)))
        .isInstanceOfSatisfying(
            InvalidOperationException.class,
            exception -> assertThat(exception.code()).isEqualTo("INVALID_TASK_TITLE"));

    verifyNoInteractions(tasks);
  }

  @Test
  void createRejectsTitlesLongerThanTheLimit() {
    String title = "a".repeat(161);

    assertThatThrownBy(() -> service.create(ownerId, new CreateTaskCommand(title)))
        .isInstanceOfSatisfying(
            InvalidOperationException.class,
            exception -> assertThat(exception.code()).isEqualTo("INVALID_TASK_TITLE"));

    verifyNoInteractions(tasks);
  }

  @Test
  void updateWithoutAnyFieldIsRejectedBeforeHittingTheRepository() {
    UUID taskId = UUID.randomUUID();

    assertThatThrownBy(() -> service.update(ownerId, taskId, new UpdateTaskCommand(null, null)))
        .isInstanceOfSatisfying(
            InvalidOperationException.class,
            exception -> assertThat(exception.code()).isEqualTo("EMPTY_TASK_UPDATE"));

    verifyNoInteractions(tasks);
  }

  @Test
  void updateChangesTitleAndCompletionOfAnOwnedTask() {
    Task task = new Task(ownerId, "Antigo");
    when(tasks.findByIdAndOwnerId(task.getId(), ownerId)).thenReturn(Optional.of(task));

    TaskView view = service.update(ownerId, task.getId(), new UpdateTaskCommand(" Novo ", true));

    assertThat(view.title()).isEqualTo("Novo");
    assertThat(view.completed()).isTrue();
    assertThat(task.getTitle()).isEqualTo("Novo");
  }

  @Test
  void updateCanTouchOnlyTheCompletionFlag() {
    Task task = new Task(ownerId, "Mantido");
    when(tasks.findByIdAndOwnerId(task.getId(), ownerId)).thenReturn(Optional.of(task));

    TaskView view = service.update(ownerId, task.getId(), new UpdateTaskCommand(null, true));

    assertThat(view.title()).isEqualTo("Mantido");
    assertThat(view.completed()).isTrue();
  }

  @Test
  void updateRejectsABlankTitleAndLeavesTheTaskUntouched() {
    Task task = new Task(ownerId, "Original");
    when(tasks.findByIdAndOwnerId(task.getId(), ownerId)).thenReturn(Optional.of(task));

    UUID taskId = task.getId();

    assertThatThrownBy(() -> service.update(ownerId, taskId, new UpdateTaskCommand("   ", null)))
        .isInstanceOfSatisfying(
            InvalidOperationException.class,
            exception -> assertThat(exception.code()).isEqualTo("INVALID_TASK_TITLE"));

    assertThat(task.getTitle()).isEqualTo("Original");
  }

  @Test
  void updateReportsNotFoundWhenTheTaskBelongsToSomeoneElse() {
    UUID taskId = UUID.randomUUID();
    when(tasks.findByIdAndOwnerId(taskId, ownerId)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.update(ownerId, taskId, new UpdateTaskCommand("x", null)))
        .isInstanceOfSatisfying(
            ResourceNotFoundException.class,
            exception -> assertThat(exception.code()).isEqualTo("TASK_NOT_FOUND"));
  }

  @Test
  void deleteRemovesAnOwnedTask() {
    Task task = new Task(ownerId, "Apagar");
    when(tasks.findByIdAndOwnerId(task.getId(), ownerId)).thenReturn(Optional.of(task));

    service.delete(ownerId, task.getId());

    verify(tasks).delete(task);
  }

  @Test
  void deleteReportsNotFoundAndDeletesNothingForForeignTasks() {
    UUID taskId = UUID.randomUUID();
    when(tasks.findByIdAndOwnerId(taskId, ownerId)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.delete(ownerId, taskId))
        .isInstanceOf(ResourceNotFoundException.class);

    verify(tasks, never()).delete(any(Task.class));
  }
}
