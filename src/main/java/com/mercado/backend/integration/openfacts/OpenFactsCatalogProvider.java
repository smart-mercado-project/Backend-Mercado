package com.mercado.backend.integration.openfacts;

import com.mercado.backend.catalog.application.port.ExternalCatalogSourceInfo;
import com.mercado.backend.catalog.application.port.ExternalProduct;
import com.mercado.backend.catalog.application.port.LookupOutcome;
import com.mercado.backend.catalog.application.port.ProductCatalogProvider;
import com.mercado.backend.catalog.model.Gtin;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

/**
 * Catalog provider backed by the Open Facts databases. It asks every configured database at once
 * and answers within {@code timeout} in total. The listed order still decides: a match counts as
 * soon as every database listed before it has answered without one, so the first database's match
 * never waits for the others. A database that has not answered by the deadline is reported as
 * failed.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.catalog.provider", havingValue = "open-facts")
public class OpenFactsCatalogProvider implements ProductCatalogProvider, DisposableBean {
  static final String LICENSE_NAME = "ODbL 1.0";
  static final String LICENSE_URL = "https://opendatacommons.org/licenses/odbl/1-0/";

  private final OpenFactsProperties properties;
  private final OpenFactsClient client;
  private final OpenFactsProductMapper mapper;
  private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

  public OpenFactsCatalogProvider(OpenFactsProperties properties, JsonMapper json) {
    this.properties = properties;
    this.client = new OpenFactsClient(properties, RestClient.builder(), json);
    this.mapper = new OpenFactsProductMapper(OpenFactsCategoryMap.load(), json);
  }

  /** What one database said about the code. */
  private sealed interface Answer {
    record Found(ExternalProduct product) implements Answer {}

    record NotFound() implements Answer {}

    record Failed() implements Answer {}
  }

  @Override
  public LookupOutcome findByGtin(Gtin gtin) {
    List<OpenFactsProperties.Database> databases = properties.databases();
    List<CompletableFuture<Answer>> answers =
        databases.stream()
            .map(database -> CompletableFuture.supplyAsync(() -> ask(database, gtin), executor))
            .toList();
    long deadline = System.nanoTime() + properties.timeout().toNanos();
    try {
      while (true) {
        Optional<LookupOutcome> decided = decide(databases, answers);
        if (decided.isPresent()) {
          return decided.get();
        }
        long remaining = deadline - System.nanoTime();
        if (remaining <= 0) {
          break;
        }
        CompletableFuture.anyOf(
                answers.stream()
                    .filter(answer -> !answer.isDone())
                    .toArray(CompletableFuture[]::new))
            .get(remaining, TimeUnit.NANOSECONDS);
      }
    } catch (TimeoutException late) {
      // Answered below with what arrived in time.
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
    } catch (ExecutionException impossible) {
      // ask() never fails: every failure is an Answer.Failed.
    }
    return atDeadline(databases, answers);
  }

  /**
   * The outcome once the listed order allows deciding, or empty while a database it needs waits.
   */
  private static Optional<LookupOutcome> decide(
      List<OpenFactsProperties.Database> databases, List<CompletableFuture<Answer>> answers) {
    List<String> withoutMatch = new ArrayList<>();
    List<String> failed = new ArrayList<>();
    for (int i = 0; i < databases.size(); i++) {
      Answer answer = answers.get(i).getNow(null);
      if (answer == null) {
        return Optional.empty();
      }
      String code = databases.get(i).code();
      switch (answer) {
        case Answer.Found found -> {
          answers.forEach(other -> other.cancel(false));
          return Optional.of(new LookupOutcome(Optional.of(found.product()), withoutMatch, failed));
        }
        case Answer.NotFound notFound -> withoutMatch.add(code);
        case Answer.Failed notAnswered -> failed.add(code);
      }
    }
    return Optional.of(new LookupOutcome(Optional.empty(), withoutMatch, failed));
  }

  /**
   * Out of time: the first match that arrived wins; databases that did not answer count as failed,
   * so their silence is retried soon rather than cached as "unknown".
   */
  private static LookupOutcome atDeadline(
      List<OpenFactsProperties.Database> databases, List<CompletableFuture<Answer>> answers) {
    List<String> withoutMatch = new ArrayList<>();
    List<String> failed = new ArrayList<>();
    for (int i = 0; i < databases.size(); i++) {
      String code = databases.get(i).code();
      Answer answer = answers.get(i).getNow(new Answer.Failed());
      switch (answer) {
        case Answer.Found found -> {
          answers.forEach(other -> other.cancel(false));
          return new LookupOutcome(Optional.of(found.product()), withoutMatch, failed);
        }
        case Answer.NotFound notFound -> withoutMatch.add(code);
        case Answer.Failed notAnswered -> failed.add(code);
      }
    }
    answers.forEach(other -> other.cancel(false));
    return new LookupOutcome(Optional.empty(), withoutMatch, failed);
  }

  private Answer ask(OpenFactsProperties.Database database, Gtin gtin) {
    try {
      Optional<ExternalProduct> mapped =
          client
              .fetchProduct(database, gtin.value())
              .flatMap(node -> mapper.map(database.code(), gtin, node));
      return mapped.<Answer>map(Answer.Found::new).orElseGet(Answer.NotFound::new);
    } catch (RuntimeException exception) {
      // Unavailable, or an answer that could not be read: either way, no answer from this one.
      log.warn(
          "Open Facts lookup failed for {} in {}: {}",
          gtin,
          database.code(),
          exception.getMessage());
      return new Answer.Failed();
    }
  }

  @Override
  public void destroy() {
    executor.shutdownNow();
  }

  @Override
  public List<ExternalCatalogSourceInfo> sources() {
    return sources(properties);
  }

  static List<ExternalCatalogSourceInfo> sources(OpenFactsProperties properties) {
    return properties.databases().stream()
        .map(
            database ->
                new ExternalCatalogSourceInfo(
                    database.code(),
                    database.displayName(),
                    LICENSE_NAME,
                    LICENSE_URL,
                    database.baseUrl()))
        .toList();
  }
}
