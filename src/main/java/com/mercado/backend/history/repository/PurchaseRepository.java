package com.mercado.backend.history.repository;

import com.mercado.backend.history.model.Purchase;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PurchaseRepository extends JpaRepository<Purchase, UUID> {
  Optional<Purchase> findByIdAndUserId(UUID id, UUID userId);

  Optional<Purchase> findBySourceSessionId(UUID sourceSessionId);

  Page<Purchase> findByUserIdOrderByCompletedAtDescIdDesc(UUID userId, Pageable pageable);
}
