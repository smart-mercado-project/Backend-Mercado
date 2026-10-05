package com.example.backend.task.api;

import com.example.backend.task.api.TaskDtos.CreateTaskRequest;
import com.example.backend.task.api.TaskDtos.TaskResponse;
import com.example.backend.task.api.TaskDtos.UpdateTaskRequest;
import com.example.backend.task.application.TaskService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/tasks")
@RequiredArgsConstructor
@Tag(name = "Tasks")
@SecurityRequirement(name = "bearerAuth")
public class TaskController {
  private final TaskService taskService;
  private final TaskApiMapper mapper;

  @GetMapping
  @Operation(summary = "List tasks")
  public List<TaskResponse> list(@AuthenticationPrincipal Jwt jwt) {
    return taskService.list(UUID.fromString(jwt.getSubject())).stream()
        .map(mapper::toResponse)
        .toList();
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(summary = "Create task")
  public TaskResponse create(
      @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateTaskRequest request) {
    return mapper.toResponse(
        taskService.create(UUID.fromString(jwt.getSubject()), mapper.toCommand(request)));
  }

  @PatchMapping("/{id}")
  @Operation(summary = "Update task")
  public TaskResponse update(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID id,
      @Valid @RequestBody UpdateTaskRequest request) {
    return mapper.toResponse(
        taskService.update(UUID.fromString(jwt.getSubject()), id, mapper.toCommand(request)));
  }

  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(summary = "Delete task")
  public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
    taskService.delete(UUID.fromString(jwt.getSubject()), id);
  }
}
