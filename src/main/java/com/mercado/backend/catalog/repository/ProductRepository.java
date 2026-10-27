package com.mercado.backend.catalog.repository;

import com.mercado.backend.catalog.model.Product;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ProductRepository extends JpaRepository<Product, UUID> {
  /** Brands of products with at least one active SKU that is verified (not an unchecked draft). */
  @Query(
      """
      select distinct p.brand from Product p
      where p.brand is not null
        and exists (
          select 1 from Sku s
          where s.productId = p.id
            and s.active = true
            and (s.catalogStatus = com.mercado.backend.catalog.model.CatalogStatus.CANONICAL
                 or s.externalSourceCode is not null))
      """)
  List<String> findBrandsOfSelectableProducts();
}
