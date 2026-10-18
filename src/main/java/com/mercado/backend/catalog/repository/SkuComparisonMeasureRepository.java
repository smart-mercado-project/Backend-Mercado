package com.mercado.backend.catalog.repository;

import com.mercado.backend.catalog.model.SkuComparisonMeasure;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SkuComparisonMeasureRepository extends JpaRepository<SkuComparisonMeasure, UUID> {
  List<SkuComparisonMeasure> findBySkuIdIn(Collection<UUID> skuIds);

  List<SkuComparisonMeasure> findBySkuIdInAndComparisonGroupId(
      Collection<UUID> skuIds, UUID comparisonGroupId);

  Optional<SkuComparisonMeasure> findBySkuIdAndComparisonGroupId(
      UUID skuId, UUID comparisonGroupId);
}
