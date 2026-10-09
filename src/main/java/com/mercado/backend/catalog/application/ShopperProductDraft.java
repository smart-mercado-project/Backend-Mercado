package com.mercado.backend.catalog.application;

import java.math.BigDecimal;
import java.util.UUID;

/** What a shopper typed for a scanned code that no catalog knows. */
public record ShopperProductDraft(
    String name, String brand, String variant, BigDecimal packageQuantity, UUID packageUnitId) {}
