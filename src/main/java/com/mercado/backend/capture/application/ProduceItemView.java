package com.mercado.backend.capture.application;

import com.mercado.backend.catalog.application.SkuView;
import java.util.List;
import java.util.UUID;

/** A produce item as clients see it, with its category path and default unit code. */
public record ProduceItemView(
    UUID id,
    String slug,
    String name,
    String species,
    List<String> aliases,
    SkuView.CategoryView category,
    String defaultUnitCode) {}
