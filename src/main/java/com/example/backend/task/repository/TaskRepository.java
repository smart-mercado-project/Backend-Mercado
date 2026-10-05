package com.example.backend.task.repository;

import com.example.backend.task.model.Task;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TaskRepository extends JpaRepository<Task, UUID> {
  List<Task> findAllByOwnerIdOrderByCreatedAtDesc(UUID ownerId);

  Optional<Task> findByIdAndOwnerId(UUID id, UUID ownerId);
}
