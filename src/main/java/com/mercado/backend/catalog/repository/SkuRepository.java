package com.mercado.backend.catalog.repository;

import com.mercado.backend.catalog.model.Sku;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SkuRepository extends JpaRepository<Sku, UUID> {
  Optional<Sku> findByIdAndActiveTrue(UUID id);
}
