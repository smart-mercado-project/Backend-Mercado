package com.mercado.backend.catalog.repository;

import com.mercado.backend.catalog.model.Product;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductRepository extends JpaRepository<Product, UUID> {}
