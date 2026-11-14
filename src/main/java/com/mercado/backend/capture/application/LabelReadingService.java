package com.mercado.backend.capture.application;

import com.mercado.backend.capture.application.LabelReading.CatalogProduct;
import com.mercado.backend.capture.application.LabelReading.CodeSource;
import com.mercado.backend.capture.application.LabelReading.Interpreter;
import com.mercado.backend.capture.application.port.InterpretedLabel;
import com.mercado.backend.capture.application.port.InterpreterUnavailableException;
import com.mercado.backend.capture.application.port.LabelInterpreter;
import com.mercado.backend.catalog.application.CatalogQueryService;
import com.mercado.backend.catalog.application.SkuView;
import com.mercado.backend.measurement.application.MeasurementUnitCatalog;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/**
 * Interprets the text of a photographed label. The rules always run; a configured language model
 * reads the label too when the limits allow, and its reading is validated against the text. Any
 * model failure falls back to the rules, so the provider never causes an error response. The
 * reading stores nothing, and logs never contain what was read; the code that names the product is
 * looked up as a barcode scan would, which may bring an external product into the catalog. The
 * method is deliberately not transactional, so no database connection is held while the model
 * works.
 */
@Slf4j
@Service
public class LabelReadingService {
  private final CatalogQueryService catalog;
  private final BrandDictionary brands;
  private final ProduceDictionary produce;
  private final AbbreviationDictionary abbreviations;
  private final LabelChecks checks;
  private final ModelReadingValidator validator = new ModelReadingValidator();
  private final LabelInterpreter model;
  private final CaptureUsageLimiter limiter;
  private final LabelProductLookup products;
  private final MeterRegistry meters;

  public LabelReadingService(
      CatalogQueryService catalog,
      BrandDictionary brands,
      ProduceDictionary produce,
      MeasurementUnitCatalog units,
      ObjectProvider<LabelInterpreter> model,
      CaptureUsageLimiter limiter,
      LabelProductLookup products,
      MeterRegistry meters) {
    this.catalog = catalog;
    this.products = products;
    this.brands = brands;
    this.produce = produce;
    this.abbreviations = AbbreviationDictionary.load();
    this.checks = new LabelChecks(units, abbreviations);
    this.model = model.getIfAvailable();
    this.limiter = limiter;
    this.meters = meters;
  }

  public LabelReading read(UUID userId, ReadLabel command) {
    return read(userId, command, new ReadingTimings());
  }

  /**
   * Reads a label and records how long each stage took: {@code rules}, {@code model} (only when the
   * model was asked), {@code lookup} (time spent waiting for the catalog product) and {@code
   * total}.
   */
  public LabelReading read(UUID userId, ReadLabel command, ReadingTimings timings) {
    long started = System.nanoTime();
    // A scanned product retired while the shopper held it only means nothing to check against.
    SkuView sku =
        command.skuId() == null ? null : catalog.findActiveSku(command.skuId()).orElse(null);
    List<TextLine> lines = LabelText.normalize(command.lines());
    Brands brandSnapshot = brands.current();
    ProduceMatcher produceMatcher = produce.current();
    LabelKind kind =
        command.kind() != null
            ? command.kind()
            : LabelKindClassifier.classify(lines, brandSnapshot, produceMatcher);
    RuleReading rules = rules(kind, lines, brandSnapshot);
    timings.record("rules", started);
    LabelProductLookup.Pending lookup = startLookup(command, rules);
    // Without a scanned product, the product the printed code names is what the label is checked
    // against. Asked for only once the label is interpreted, so the lookup runs while the model
    // works.
    Supplier<SkuView> checkedAgainst =
        sku != null
                || command.skuId() != null
                || lookup == null
                || lookup.source() != CodeSource.PRINTED_CODE
            ? () -> sku
            : () -> awaitProduct(lookup, timings).map(CatalogProduct::sku).orElse(null);

    LabelReading reading =
        model == null
            ? assemble(
                kind,
                rules.label(),
                checkedAgainst,
                Interpreter.RULES,
                RuleBasedLabelInterpreter.VERSION)
            : withModel(userId, command, lines, rules, checkedAgainst, brandSnapshot, timings);
    reading = withCatalogProduct(reading, command, lookup, timings);
    timings.record("total", started);

    meters
        .counter(
            "capture.readings",
            "kind",
            reading.kind().name(),
            "interpreter",
            reading.interpreter().name(),
            "confidence",
            reading.confidence().name())
        .increment();
    log.info(
        "Label read: kind={} requested={} interpreter={} confidence={} lines={} image={}"
            + " product={} rulesMs={} modelMs={} lookupWaitMs={} durationMs={}",
        reading.kind(),
        command.kind() == null ? "AUTO" : command.kind(),
        reading.interpreter(),
        reading.confidence(),
        lines.size(),
        command.image() != null,
        reading.catalogProduct() == null ? "NONE" : reading.catalogProduct().source(),
        timings.wholeMillis("rules"),
        timings.wholeMillis("model"),
        timings.wholeMillis("lookup"),
        timings.wholeMillis("total"));
    return reading;
  }

  private Optional<CatalogProduct> awaitProduct(
      LabelProductLookup.Pending pending, ReadingTimings timings) {
    long waitStarted = System.nanoTime();
    try {
      return products.await(pending);
    } finally {
      timings.record("lookup", waitStarted);
    }
  }

  /**
   * Starts looking up the code that names the label's product before the label is interpreted, so
   * the lookup runs while the model works: the code read in the photo, or, without a scanned
   * product, the GTIN the rules found in the text.
   */
  private LabelProductLookup.Pending startLookup(ReadLabel command, RuleReading rules) {
    LabelProductLookup.Pending printed =
        products.start(command.printedBarcode(), CodeSource.PRINTED_CODE);
    if (printed != null || command.skuId() != null) {
      return printed;
    }
    return rules
        .candidates()
        .gtin()
        .map(gtin -> products.start(gtin.value(), CodeSource.LABEL_TEXT))
        .orElse(null);
  }

  /**
   * Adds the catalog product the label's code names. Without a printed code or a scanned product,
   * the code is the GTIN in the final reading, which the model may have read differently from the
   * rules; a lookup for another code is left to finish in the background.
   */
  private LabelReading withCatalogProduct(
      LabelReading reading,
      ReadLabel command,
      LabelProductLookup.Pending lookup,
      ReadingTimings timings) {
    LabelProductLookup.Pending pending = lookup;
    boolean fromText = pending == null || pending.source() == CodeSource.LABEL_TEXT;
    if (fromText && command.skuId() == null) {
      String gtin = reading.gtin();
      if (gtin == null) {
        pending = null;
      } else if (pending == null || !pending.isFor(gtin)) {
        pending = products.start(gtin, CodeSource.LABEL_TEXT);
      }
    }
    return pending == null
        ? reading
        : awaitProduct(pending, timings).map(reading::withCatalogProduct).orElse(reading);
  }

  /** What the rules read for one kind, with the candidates the model is checked against. */
  private record RuleReading(LabelKind kind, LabelCandidates candidates, ResolvedLabel label) {}

  private RuleReading rules(LabelKind kind, List<TextLine> lines, Brands brandSnapshot) {
    LabelCandidates candidates = LabelCandidates.from(lines, kind);
    return new RuleReading(
        kind,
        candidates,
        new RuleBasedLabelInterpreter(abbreviations, brandSnapshot).interpret(kind, candidates));
  }

  private LabelReading withModel(
      UUID userId,
      ReadLabel command,
      List<TextLine> lines,
      RuleReading rules,
      Supplier<SkuView> sku,
      Brands brandSnapshot,
      ReadingTimings timings) {
    Optional<CaptureUsageLimiter.Denial> denial = limiter.tryAcquire(userId);
    if (denial.isPresent()) {
      return fallback(rules, sku, denial.get().name());
    }
    Timer.Sample sample = Timer.start(meters);
    long asked = System.nanoTime();
    try {
      InterpretedLabel interpreted;
      try {
        interpreted = model.interpret(command.kind(), lines, Optional.ofNullable(command.image()));
      } finally {
        timings.record("model", asked);
      }
      // Asked to decide, the model also sees the image, so its kind wins over the rules' guess.
      RuleReading checked =
          command.kind() == null && interpreted.kind() != null && interpreted.kind() != rules.kind()
              ? rules(interpreted.kind(), lines, brandSnapshot)
              : rules;
      ModelReadingValidator.Validation validation =
          validator.validate(checked.kind(), interpreted, checked.candidates(), checked.label());
      limiter.recordSuccess();
      sample.stop(latency("success"));
      validation
          .rejected()
          .forEach(
              field -> meters.counter("capture.validation.rejected", "field", field).increment());
      return assemble(checked.kind(), validation.label(), sku, Interpreter.LLM, model.version());
    } catch (InterpreterUnavailableException failure) {
      limiter.recordFailure(failure.reason(), failure.retryAfter());
      sample.stop(latency("failure"));
      log.warn("Label model unavailable: reason={} ({})", failure.reason(), failure.getMessage());
      return fallback(rules, sku, failure.reason().name());
    }
  }

  /**
   * Grades the reading and, for a produce sign, names the produce item it shows. A sign without a
   * printed unit takes the unit the item is usually sold by instead of assuming kilograms.
   */
  private LabelReading assemble(
      LabelKind kind,
      ResolvedLabel label,
      Supplier<SkuView> checkedAgainst,
      Interpreter interpreter,
      String interpreterVersion) {
    if (kind != LabelKind.PRODUCE_SIGN) {
      return checks.assemble(kind, label, checkedAgainst.get(), interpreter, interpreterVersion);
    }
    Optional<ProduceItemView> match = produce.current().match(label.name());
    ResolvedLabel adjusted = label;
    if (match.isPresent() && label.unitAssumed() && label.unitPrice() != null) {
      PriceUnit unit = PriceUnit.valueOf(match.get().defaultUnitCode());
      adjusted =
          new ResolvedLabel(
              label.prices(),
              new ResolvedLabel.UnitPrice(label.unitPrice().amount(), unit),
              label.name(),
              label.brand(),
              label.packageQuantity(),
              label.packageUnit(),
              label.gtin(),
              label.multibuy(),
              label.ambiguous(),
              label.inferredCents(),
              true);
    }
    return checks
        .assemble(kind, adjusted, checkedAgainst.get(), interpreter, interpreterVersion)
        .withProduceMatch(match.orElse(null));
  }

  private LabelReading fallback(RuleReading rules, Supplier<SkuView> sku, String reason) {
    meters.counter("capture.fallbacks", "reason", reason).increment();
    return assemble(
        rules.kind(), rules.label(), sku, Interpreter.RULES, RuleBasedLabelInterpreter.VERSION);
  }

  private Timer latency(String outcome) {
    return Timer.builder("capture.model.latency")
        .tag("model", model.version())
        .tag("outcome", outcome)
        .register(meters);
  }
}
