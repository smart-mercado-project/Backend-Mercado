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
  private final AbbreviationDictionary abbreviations;
  private final LabelChecks checks;
  private final ModelReadingValidator validator = new ModelReadingValidator();
  private final LabelInterpreter model;
  private final CaptureUsageLimiter limiter;
  private final MeterRegistry meters;

  public LabelReadingService(
      CatalogQueryService catalog,
      BrandDictionary brands,
      MeasurementUnitCatalog units,
      ObjectProvider<LabelInterpreter> model,
      CaptureUsageLimiter limiter,
      MeterRegistry meters) {
    this.catalog = catalog;
    this.brands = brands;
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
    LabelKind kind = command.kind();
    List<TextLine> lines = LabelText.normalize(command.lines());
    LabelCandidates candidates = LabelCandidates.from(lines, kind);
    ResolvedLabel rules =
        new RuleBasedLabelInterpreter(abbreviations, brands.current()).interpret(kind, candidates);

    LabelReading reading =
        model == null
            ? checks.assemble(
                kind, rules, sku, Interpreter.RULES, RuleBasedLabelInterpreter.VERSION)
            : withModel(userId, command, lines, candidates, rules, sku);

    meters
        .counter(
            "capture.readings",
            "kind",
            kind.name(),
            "interpreter",
            reading.interpreter().name(),
            "confidence",
            reading.confidence().name())
        .increment();
    log.info(
        "Label read: kind={} interpreter={} confidence={} lines={} image={} durationMs={}",
        kind,
        reading.interpreter(),
        reading.confidence(),
        lines.size(),
        command.image() != null,
        (System.nanoTime() - started) / 1_000_000);
    return reading;
  }

  private LabelReading withModel(
      UUID userId,
      ReadLabel command,
      List<TextLine> lines,
      LabelCandidates candidates,
      ResolvedLabel rules,
      SkuView sku) {
    LabelKind kind = command.kind();
    Optional<CaptureUsageLimiter.Denial> denial = limiter.tryAcquire(userId);
    if (denial.isPresent()) {
      return fallback(kind, rules, sku, denial.get().name());
    }
    Timer.Sample sample = Timer.start(meters);
    try {
      InterpretedLabel interpreted =
          model.interpret(kind, lines, Optional.ofNullable(command.image()));
      ModelReadingValidator.Validation validation =
          validator.validate(kind, interpreted, candidates, rules);
      limiter.recordSuccess();
      sample.stop(latency("success"));
      validation
          .rejected()
          .forEach(
              field -> meters.counter("capture.validation.rejected", "field", field).increment());
      return checks.assemble(kind, validation.label(), sku, Interpreter.LLM, model.version());
    } catch (InterpreterUnavailableException failure) {
      limiter.recordFailure(failure.reason(), failure.retryAfter());
      sample.stop(latency("failure"));
      log.warn("Label model unavailable: reason={} ({})", failure.reason(), failure.getMessage());
      return fallback(kind, rules, sku, failure.reason().name());
    }
  }

  private LabelReading fallback(LabelKind kind, ResolvedLabel rules, SkuView sku, String reason) {
    meters.counter("capture.fallbacks", "reason", reason).increment();
    return checks.assemble(kind, rules, sku, Interpreter.RULES, RuleBasedLabelInterpreter.VERSION);
  }

  private Timer latency(String outcome) {
    return Timer.builder("capture.model.latency")
        .tag("model", model.version())
        .tag("outcome", outcome)
        .register(meters);
  }
}
