package com.example.backend.task.api;

import com.example.backend.task.application.CreateTaskCommand;
import com.example.backend.task.application.TaskView;
import com.example.backend.task.application.UpdateTaskCommand;
import org.springframework.stereotype.Component;

@Component
public class TaskApiMapper {
  public CreateTaskCommand toCommand(TaskDtos.CreateTaskRequest request) {
    return new CreateTaskCommand(request.title());
  }

  public UpdateTaskCommand toCommand(TaskDtos.UpdateTaskRequest request) {
    return new UpdateTaskCommand(request.title(), request.completed());
  }

  public TaskDtos.TaskResponse toResponse(TaskView view) {
    return new TaskDtos.TaskResponse(
        view.id(), view.title(), view.completed(), view.createdAt(), view.updatedAt());
  }
}
