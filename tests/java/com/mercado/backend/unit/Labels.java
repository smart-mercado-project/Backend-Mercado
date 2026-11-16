package com.mercado.backend.unit;

import com.mercado.backend.capture.application.AbbreviationDictionary;
import com.mercado.backend.capture.application.Brands;
import com.mercado.backend.capture.application.LabelCandidates;
import com.mercado.backend.capture.application.LabelChecks;
import com.mercado.backend.capture.application.LabelKind;
import com.mercado.backend.capture.application.LabelReading;
import com.mercado.backend.capture.application.LabelText;
import com.mercado.backend.capture.application.RawLine;
import com.mercado.backend.capture.application.RuleBasedLabelInterpreter;
import com.mercado.backend.catalog.application.SkuView;
import com.mercado.backend.catalog.model.CatalogStatus;
import com.mercado.backend.catalog.model.SellingMode;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** Builds OCR lines and runs the rule-based reading pipeline for label tests. */
final class Labels {
  static final AbbreviationDictionary ABBREVIATIONS = AbbreviationDictionary.load();
  static final Brands BRANDS =
      Brands.of(List.of("Vitarella", "Pilão", "Lacta", "Melitta", "Três Corações", "União"));
  static final LabelChecks CHECKS = new LabelChecks(Units.CATALOG, ABBREVIATIONS);

  private Labels() {}

  /** A full-width line at {@code top} with the given print height. */
  static RawLine line(String text, int top, int height) {
    return new RawLine(text, 10, top, 300, height);
  }

  static RawLine line(String text, int left, int top, int width, int height) {
    return new RawLine(text, left, top, width, height);
  }

  static LabelCandidates candidates(LabelKind kind, RawLine... lines) {
    return LabelCandidates.from(LabelText.normalize(List.of(lines)), kind);
  }

  static LabelReading shelf(RawLine... lines) {
    return read(LabelKind.SHELF_LABEL, null, lines);
  }

  static LabelReading sign(RawLine... lines) {
    return read(LabelKind.PRODUCE_SIGN, null, lines);
  }

  static LabelReading read(LabelKind kind, SkuView sku, RawLine... lines) {
    LabelCandidates candidates = candidates(kind, lines);
    return CHECKS.assemble(
        kind,
        new RuleBasedLabelInterpreter(ABBREVIATIONS, BRANDS).interpret(kind, candidates),
        sku,
        LabelReading.Interpreter.RULES,
        RuleBasedLabelInterpreter.VERSION);
  }

  static SkuView sku(String name, String brand, String quantity, String unit) {
    return new SkuView(
        UUID.randomUUID(),
        name,
        brand,
        null,
        quantity == null ? null : new BigDecimal(quantity),
        unit,
        SellingMode.FIXED_PACKAGE,
        null,
        null,
        CatalogStatus.CANONICAL,
        null,
        false);
  }

  static BigDecimal money(String amount) {
    return new BigDecimal(amount);
  }
}
