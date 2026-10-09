package com.mercado.backend.catalog.application;

import com.mercado.backend.catalog.model.Gtin;
import com.mercado.backend.catalog.model.Product;
import com.mercado.backend.catalog.model.ProductIdentifier;
import com.mercado.backend.catalog.model.Sku;
import com.mercado.backend.catalog.repository.ProductIdentifierRepository;
import com.mercado.backend.catalog.repository.ProductRepository;
import com.mercado.backend.catalog.repository.SkuRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates a shared, PROVISIONAL SKU from a shopper's manual entry for an unknown barcode, so the
 * next scan of the same code finds it. The author is recorded for moderation.
 */
@Service
@RequiredArgsConstructor
public class ShopperSkuService {
  private final ProductRepository products;
  private final SkuRepository skus;
  private final ProductIdentifierRepository identifiers;
  private final Clock clock;

  /** Returns the SKU id for the code, creating a shopper SKU when the code is still unknown. */
  @Transactional
  public UUID findOrCreate(UUID userId, Gtin gtin, ShopperProductDraft draft) {
    return identifiers
        .findByNormalizedValue(gtin.normalized())
        .map(ProductIdentifier::getSkuId)
        .orElseGet(() -> create(userId, gtin, draft));
  }

  private UUID create(UUID userId, Gtin gtin, ShopperProductDraft draft) {
    Instant now = Instant.now(clock);
    Product product = products.save(Product.create(draft.name(), draft.brand(), null, now));
    Sku sku =
        skus.save(
            Sku.createdByShopper(
                product.getId(),
                draft.variant(),
                draft.packageQuantity(),
                draft.packageUnitId(),
                userId,
                now));
    identifiers.saveAndFlush(ProductIdentifier.of(sku.getId(), gtin, now));
    return sku.getId();
  }
}
