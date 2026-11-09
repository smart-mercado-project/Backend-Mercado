package com.mercado.backend.capture.repository;

import com.mercado.backend.capture.model.ProduceItem;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProduceItemRepository extends JpaRepository<ProduceItem, UUID> {
  List<ProduceItem> findByActiveTrueOrderBySortOrderAscNameAsc();

  Optional<ProduceItem> findBySlugAndActiveTrue(String slug);
}
