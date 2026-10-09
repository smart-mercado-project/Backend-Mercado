package com.mercado.backend.catalog.repository;

import com.mercado.backend.catalog.model.ProductIdentifier;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductIdentifierRepository extends JpaRepository<ProductIdentifier, UUID> {
  Optional<ProductIdentifier> findByNormalizedValue(String normalizedValue);
}
