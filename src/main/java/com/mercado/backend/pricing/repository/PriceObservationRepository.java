package com.mercado.backend.pricing.repository;

import com.mercado.backend.pricing.model.PriceObservation;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PriceObservationRepository extends JpaRepository<PriceObservation, UUID> {
  List<PriceObservation> findByCreatedByUserIdOrderByObservedAtDesc(UUID userId);

  List<PriceObservation> findByCreatedByUserIdAndSkuIdInOrderByObservedAtDescCreatedAtDesc(
      UUID userId, Collection<UUID> skuIds);

  List<PriceObservation> findByCreatedByUserIdAndSkuIdOrderByObservedAtDescCreatedAtDesc(
      UUID userId, UUID skuId);
}
