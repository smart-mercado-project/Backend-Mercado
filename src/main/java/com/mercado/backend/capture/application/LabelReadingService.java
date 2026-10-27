package com.mercado.backend.capture.application;

import com.mercado.backend.capture.application.LabelReading.Interpreter;
import com.mercado.backend.catalog.application.CatalogQueryService;
import com.mercado.backend.catalog.application.SkuNotFoundException;
import com.mercado.backend.catalog.application.SkuView;
import com.mercado.backend.measurement.application.MeasurementUnitCatalog;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Interprets the text of a photographed label. Nothing is stored. The method is deliberately not
 * transactional, so no database connection is held while an interpreter works.
 */
@Service
public class LabelReadingService {
  private final CatalogQueryService catalog;
  private final BrandDictionary brands;
  private final AbbreviationDictionary abbreviations;
  private final LabelChecks checks;

  public LabelReadingService(
      CatalogQueryService catalog, BrandDictionary brands, MeasurementUnitCatalog units) {
    this.catalog = catalog;
    this.brands = brands;
    this.abbreviations = AbbreviationDictionary.load();
    this.checks = new LabelChecks(units, abbreviations);
  }

  public LabelReading read(UUID userId, ReadLabel command) {
    SkuView sku =
        command.skuId() == null
            ? null
            : catalog.findActiveSku(command.skuId()).orElseThrow(SkuNotFoundException::new);
    List<TextLine> lines = LabelText.normalize(command.lines());
    LabelCandidates candidates = LabelCandidates.from(lines, command.kind());
    ResolvedLabel rules =
        new RuleBasedLabelInterpreter(abbreviations, brands.current())
            .interpret(command.kind(), candidates);
    return checks.assemble(
        command.kind(), rules, sku, Interpreter.RULES, RuleBasedLabelInterpreter.VERSION);
  }
}
