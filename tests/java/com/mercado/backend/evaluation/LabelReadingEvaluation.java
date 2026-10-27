package com.mercado.backend.evaluation;

import com.mercado.backend.capture.application.AbbreviationDictionary;
import com.mercado.backend.capture.application.Brands;
import com.mercado.backend.capture.application.LabelCandidates;
import com.mercado.backend.capture.application.LabelChecks;
import com.mercado.backend.capture.application.LabelImage;
import com.mercado.backend.capture.application.LabelKind;
import com.mercado.backend.capture.application.LabelReading;
import com.mercado.backend.capture.application.LabelText;
import com.mercado.backend.capture.application.ModelReadingValidator;
import com.mercado.backend.capture.application.RawLine;
import com.mercado.backend.capture.application.ResolvedLabel;
import com.mercado.backend.capture.application.RuleBasedLabelInterpreter;
import com.mercado.backend.capture.application.TextLine;
import com.mercado.backend.capture.application.port.InterpretedLabel;
import com.mercado.backend.capture.application.port.InterpreterUnavailableException;
import com.mercado.backend.integration.gemini.GeminiProperties;
import com.mercado.backend.integration.gemini.GeminiStructuredClient;
import com.mercado.backend.integration.llm.LlmLabelInterpreter;
import com.mercado.backend.integration.llm.LlmProperties;
import com.mercado.backend.measurement.application.MeasurementUnitCatalog;
import com.mercado.backend.measurement.application.Unit;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Compares rule-based and LLM label reading on recorded labels ({@code ./gradlew captureEval}). The
 * LLM column runs only when {@code GEMINI_API_KEY} is set. The report separates OCR misses (the
 * right price is not in the text at all) from interpretation misses, and counts the serious error:
 * a wrong price preselected.
 */
@Tag("capture-eval")
class LabelReadingEvaluation {
  private static final Path LABELS = Path.of("tests/resources/capture/labels");
  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final AbbreviationDictionary ABBREVIATIONS = AbbreviationDictionary.load();
  private static final LabelChecks CHECKS = new LabelChecks(units(), ABBREVIATIONS);

  private record Case(
      String file, LabelKind kind, List<RawLine> lines, LabelImage image, Expected expected) {}

  private record Expected(BigDecimal price, BigDecimal unitPrice, String name, String brand) {}

  private static final class Score {
    int cases;
    int priceInText;
    int correct;
    int wrongPreselected;
    int nameCases;
    int nameCorrect;
    int brandCases;
    int brandCorrect;
    int fallbacks;
    int rejectedFields;
    final List<Long> latenciesMs = new ArrayList<>();
    final List<String> misses = new ArrayList<>();
  }

  @Test
  void evaluate() throws IOException {
    List<Case> cases = load();
    Brands brands = Brands.of(curatedBrands());
    RuleBasedLabelInterpreter rules = new RuleBasedLabelInterpreter(ABBREVIATIONS, brands);
    Optional<LlmLabelInterpreter> model = model();
    ModelReadingValidator validator = new ModelReadingValidator();

    Score ruleScore = new Score();
    Score modelScore = new Score();
    for (Case label : cases) {
      List<TextLine> lines = LabelText.normalize(label.lines());
      LabelCandidates candidates = LabelCandidates.from(lines, label.kind());
      ResolvedLabel byRules = rules.interpret(label.kind(), candidates);
      score(ruleScore, label, lines, assemble(label, byRules, RuleBasedLabelInterpreter.VERSION));
      if (model.isPresent()) {
        long started = System.nanoTime();
        try {
          InterpretedLabel read =
              model.get().interpret(label.kind(), lines, Optional.ofNullable(label.image()));
          ModelReadingValidator.Validation validation =
              validator.validate(label.kind(), read, candidates, byRules);
          modelScore.rejectedFields += validation.rejected().size();
          modelScore.latenciesMs.add((System.nanoTime() - started) / 1_000_000);
          score(
              modelScore, label, lines, assemble(label, validation.label(), model.get().version()));
        } catch (InterpreterUnavailableException failure) {
          modelScore.fallbacks++;
          modelScore.latenciesMs.add((System.nanoTime() - started) / 1_000_000);
          score(modelScore, label, lines, assemble(label, byRules, "fallback:" + failure.reason()));
        }
      }
    }
    String report = report(cases.size(), ruleScore, model.isPresent() ? modelScore : null);
    Path out =
        Path.of(System.getenv().getOrDefault("CAPTURE_EVAL_REPORT", "build/capture-eval.md"));
    Files.createDirectories(out.getParent());
    Files.writeString(out, report);
    System.out.println(report);
  }

  private static LabelReading assemble(Case label, ResolvedLabel resolved, String version) {
    return CHECKS.assemble(label.kind(), resolved, null, LabelReading.Interpreter.RULES, version);
  }

  private static void score(Score score, Case label, List<TextLine> lines, LabelReading reading) {
    score.cases++;
    Expected expected = label.expected();
    Optional<BigDecimal> selected =
        reading.prices().stream()
            .filter(LabelReading.Price::selected)
            .map(LabelReading.Price::amount)
            .findFirst();
    if (expected.price() == null) {
      if (selected.isEmpty()) score.correct++;
      else score.wrongPreselected++;
    } else {
      if (inText(expected.price(), lines)) score.priceInText++;
      if (selected.isPresent() && selected.get().compareTo(expected.price()) == 0) {
        score.correct++;
      } else {
        if (selected.isPresent()) score.wrongPreselected++;
        score.misses.add(
            label.file()
                + ": expected "
                + expected.price()
                + ", selected "
                + selected.map(BigDecimal::toPlainString).orElse("none"));
      }
    }
    if (expected.name() != null) {
      score.nameCases++;
      if (reading.name() != null
          && LabelText.fold(reading.name()).equals(LabelText.fold(expected.name()))) {
        score.nameCorrect++;
      }
    }
    if (expected.brand() != null) {
      score.brandCases++;
      if (reading.brand() != null
          && LabelText.fold(reading.brand()).equals(LabelText.fold(expected.brand()))) {
        score.brandCorrect++;
      }
    }
  }

  /** Whether the expected price's digits appear in the OCR text at all. */
  private static boolean inText(BigDecimal price, List<TextLine> lines) {
    String digits = price.setScale(2).toPlainString().replace(".", "");
    return lines.stream()
        .map(line -> line.text().replaceAll("[^\\d ]", " ").replaceAll("\\s+", ""))
        .anyMatch(text -> text.contains(digits));
  }

  private static String report(int total, Score rules, Score model) {
    StringBuilder out = new StringBuilder("# Label reading evaluation\n\n");
    out.append("Cases: ").append(total).append("\n\n");
    out.append("| Metric | Rules | LLM |\n|---|---|---|\n");
    row(
        out,
        "Correct price in the OCR text",
        rules.priceInText,
        rules.cases,
        model == null ? null : model.priceInText);
    row(
        out,
        "Correct price selected",
        rules.correct,
        rules.cases,
        model == null ? null : model.correct);
    row(
        out,
        "Wrong price preselected",
        rules.wrongPreselected,
        rules.cases,
        model == null ? null : model.wrongPreselected);
    row(
        out,
        "Name correct",
        rules.nameCorrect,
        rules.nameCases,
        model == null ? null : model.nameCorrect);
    row(
        out,
        "Brand correct",
        rules.brandCorrect,
        rules.brandCases,
        model == null ? null : model.brandCorrect);
    if (model == null) {
      out.append("\nLLM not evaluated: set GEMINI_API_KEY to include it.\n");
    } else {
      List<Long> sorted = model.latenciesMs.stream().sorted().toList();
      out.append("\nLLM fallbacks to rules: ")
          .append(model.fallbacks)
          .append("; fields rejected by validation: ")
          .append(model.rejectedFields)
          .append("; latency p50 ")
          .append(percentile(sorted, 0.5))
          .append(" ms, p95 ")
          .append(percentile(sorted, 0.95))
          .append(" ms\n");
    }
    misses(out, "Rules", rules);
    if (model != null) misses(out, "LLM", model);
    return out.toString();
  }

  private static void row(StringBuilder out, String metric, int rules, int cases, Integer model) {
    out.append("| ")
        .append(metric)
        .append(" | ")
        .append(share(rules, cases))
        .append(" | ")
        .append(model == null ? "-" : share(model, cases))
        .append(" |\n");
  }

  private static String share(int count, int cases) {
    return cases == 0 ? "-" : count + "/" + cases + " (" + Math.round(100.0 * count / cases) + "%)";
  }

  private static long percentile(List<Long> sorted, double p) {
    return sorted.isEmpty()
        ? 0
        : sorted.get((int) Math.min(sorted.size() - 1, Math.floor(p * sorted.size())));
  }

  private static void misses(StringBuilder out, String title, Score score) {
    if (!score.misses.isEmpty()) {
      out.append("\n## ").append(title).append(" misses\n\n");
      score.misses.forEach(miss -> out.append("- ").append(miss).append('\n'));
    }
  }

  private static List<Case> load() throws IOException {
    List<Case> cases = new ArrayList<>();
    try (Stream<Path> files = Files.list(LABELS)) {
      for (Path file : files.filter(f -> f.toString().endsWith(".json")).sorted().toList()) {
        JsonNode root = JSON.readTree(Files.readString(file));
        List<RawLine> lines = new ArrayList<>();
        for (JsonNode line : root.path("lines")) {
          JsonNode box = line.path("box");
          lines.add(
              new RawLine(
                  line.path("text").asString(),
                  box.path("left").intValue(),
                  box.path("top").intValue(),
                  box.path("width").intValue(),
                  box.path("height").intValue()));
        }
        LabelImage image = null;
        if (root.path("image").isString()) {
          Path crop = file.resolveSibling(root.path("image").asString());
          if (Files.exists(crop)) {
            image = new LabelImage("image/jpeg", Files.readAllBytes(crop));
          }
        }
        JsonNode expected = root.path("expected");
        cases.add(
            new Case(
                file.getFileName().toString(),
                LabelKind.valueOf(root.path("kind").asString()),
                lines,
                image,
                new Expected(
                    decimal(expected.path("price")),
                    decimal(expected.path("unitPrice")),
                    text(expected.path("name")),
                    text(expected.path("brand")))));
      }
    }
    return cases;
  }

  private static Optional<LlmLabelInterpreter> model() {
    String key = System.getenv("GEMINI_API_KEY");
    if (key == null || key.isBlank()) {
      return Optional.empty();
    }
    LlmProperties llm = new LlmProperties("gemini", Duration.ofSeconds(10), 512);
    GeminiProperties gemini =
        new GeminiProperties(
            key,
            System.getenv("CAPTURE_GEMINI_MODEL"),
            null,
            null,
            System.getenv("CAPTURE_GEMINI_MEDIA_RESOLUTION"));
    return Optional.of(
        new LlmLabelInterpreter(
            new GeminiStructuredClient(gemini, llm, JSON), llm, JSON, new SimpleMeterRegistry()));
  }

  private static List<String> curatedBrands() throws IOException {
    return Files.readAllLines(Path.of("src/main/resources/capture/brands.txt")).stream()
        .filter(line -> !line.isBlank() && !line.startsWith("#"))
        .map(String::strip)
        .toList();
  }

  private static BigDecimal decimal(JsonNode node) {
    return node.isString() || node.isNumber() ? new BigDecimal(node.asString()) : null;
  }

  private static String text(JsonNode node) {
    return node.isString() ? node.asString() : null;
  }

  private static MeasurementUnitCatalog units() {
    return MeasurementUnitCatalog.of(
        List.of(
            unit("10000000-0000-0000-0000-000000000001", "G", "MASS", "1"),
            unit("10000000-0000-0000-0000-000000000002", "KG", "MASS", "1000"),
            unit("10000000-0000-0000-0000-000000000003", "ML", "VOLUME", "1"),
            unit("10000000-0000-0000-0000-000000000004", "L", "VOLUME", "1000"),
            unit("10000000-0000-0000-0000-000000000007", "UNIT", "COUNT", "1")));
  }

  private static Unit unit(String id, String code, String dimension, String factor) {
    return new Unit(
        UUID.fromString(id), code, code.toLowerCase(), dimension, new BigDecimal(factor), true);
  }
}
