package com.mercado.backend.catalog.repository;

import com.mercado.backend.catalog.model.Category;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CategoryRepository extends JpaRepository<Category, UUID> {
  Optional<Category> findBySlugAndActiveTrue(String slug);
}
