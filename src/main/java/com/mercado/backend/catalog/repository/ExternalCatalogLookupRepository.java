package com.mercado.backend.catalog.repository;

import com.mercado.backend.catalog.model.ExternalCatalogLookup;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExternalCatalogLookupRepository
    extends JpaRepository<ExternalCatalogLookup, UUID> {
  List<ExternalCatalogLookup> findByNormalizedGtin(String normalizedGtin);

  Optional<ExternalCatalogLookup> findBySourceCodeAndNormalizedGtin(
      String sourceCode, String normalizedGtin);
}
