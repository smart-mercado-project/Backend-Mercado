package com.mercado.backend.catalog.repository;

import com.mercado.backend.catalog.model.ComparisonGroup;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ComparisonGroupRepository extends JpaRepository<ComparisonGroup, UUID> {
  Optional<ComparisonGroup> findByIdAndActiveTrue(UUID id);

  Optional<ComparisonGroup> findFirstByComparisonUnitIdAndActiveTrueOrderByCreatedAtAsc(
      UUID comparisonUnitId);

  List<ComparisonGroup> findByActiveTrueOrderByNameAsc();
}
