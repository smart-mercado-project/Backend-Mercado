package com.mercado.backend.catalog.repository;

import com.mercado.backend.catalog.model.ProductIdentifier;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductIdentifierRepository extends JpaRepository<ProductIdentifier, UUID> {
  Optional<ProductIdentifier> findByNormalizedValue(String normalizedValue);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query(
      "select identifier from ProductIdentifier identifier where identifier.normalizedValue = :value")
  Optional<ProductIdentifier> findByNormalizedValueForUpdate(@Param("value") String value);
}
