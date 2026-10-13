package com.mercado.backend.catalog.repository;

import com.mercado.backend.catalog.model.ExternalCatalogSource;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExternalCatalogSourceRepository
    extends JpaRepository<ExternalCatalogSource, String> {}
