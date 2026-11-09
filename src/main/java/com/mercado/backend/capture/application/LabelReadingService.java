package com.mercado.backend.capture.application;

import com.mercado.backend.capture.application.LabelReading.Interpreter;
import com.mercado.backend.capture.application.port.InterpretedLabel;
import com.mercado.backend.capture.application.port.InterpreterUnavailableException;
import com.mercado.backend.capture.application.port.LabelInterpreter;
import com.mercado.backend.catalog.application.CatalogQueryService;
import com.mercado.backend.catalog.application.SkuNotFoundException;
import com.mercado.backend.catalog.application.SkuView;
import com.mercado.backend.measurement.application.MeasurementUnitCatalog;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/**
 * Interprets the text of a photographed label. The rules always run; a configured language model
 * reads the label too when the limits allow, and its reading is validated against the text. Any
 * model failure falls back to the rules, so the provider never causes an error response. Nothing is
 * stored, and logs never contain what was read. The method is deliberately not transactional, so no
 * database connection is held while the model works.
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
  private final MeterRegistry meters;

  public LabelReadingService(
      CatalogQueryService catalog,
      BrandDictionary brands,
      ProduceDictionary produce,
      MeasurementUnitCatalog units,
      ObjectProvider<LabelInterpreter> model,
      CaptureUsageLimiter limiter,
      MeterRegistry meters) {
    this.catalog = catalog;
    this.brands = brands;
    this.produce = produce;
    this.abbreviations = AbbreviationDictionary.load();
    this.checks = new LabelChecks(units, abbreviations);
    this.model = model.getIfAvailable();
    this.limiter = limiter;
    this.meters = meters;
  }

  public LabelReading read(UUID userId, ReadLabel command) {
    long started = System.nanoTime();
    SkuView sku =
        command.skuId() == null
            ? null
            : catalog.findActiveSku(command.skuId()).orElseThrow(SkuNotFoundException::new);
    List<TextLine> lines = LabelText.normalize(command.lines());
    Brands brandSnapshot = brands.current();
    ProduceMatcher produceMatcher = produce.current();
    LabelKind kind =
        command.kind() != null
            ? command.kind()
            : LabelKindClassifier.classify(lines, brandSnapshot, produceMatcher);
    RuleReading rules = rules(kind, lines, brandSnapshot);

    LabelReading reading =
        model == null
            ? assemble(
                kind, rules.label(), sku, Interpreter.RULES, RuleBasedLabelInterpreter.VERSION)
            : withModel(userId, command, lines, rules, sku, brandSnapshot);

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
            + " durationMs={}",
        reading.kind(),
        command.kind() == null ? "AUTO" : command.kind(),
        reading.interpreter(),
        reading.confidence(),
        lines.size(),
        command.image() != null,
        (System.nanoTime() - started) / 1_000_000);
    return reading;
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
      SkuView sku,
      Brands brandSnapshot) {
    Optional<CaptureUsageLimiter.Denial> denial = limiter.tryAcquire(userId);
    if (denial.isPresent()) {
      return fallback(rules, sku, denial.get().name());
    }
    Timer.Sample sample = Timer.start(meters);
    try {
      InterpretedLabel interpreted =
          model.interpret(command.kind(), lines, Optional.ofNullable(command.image()));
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
      SkuView sku,
      Interpreter interpreter,
      String interpreterVersion) {
    if (kind != LabelKind.PRODUCE_SIGN) {
      return checks.assemble(kind, label, sku, interpreter, interpreterVersion);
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
        .assemble(kind, adjusted, sku, interpreter, interpreterVersion)
        .withProduceMatch(match.orElse(null));
  }

  private LabelReading fallback(RuleReading rules, SkuView sku, String reason) {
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
