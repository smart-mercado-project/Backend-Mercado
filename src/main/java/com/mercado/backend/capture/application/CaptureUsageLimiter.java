package com.mercado.backend.capture.application;

import com.mercado.backend.capture.application.port.InterpreterUnavailableException.Reason;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Decides whether a reading may use the language model: per-user and daily totals that keep the
 * spend within budget, a pause after the provider rate-limits us, and a circuit that opens after
 * consecutive failures. State is in memory; the API runs as one instance, and a restart only resets
 * counters in the shoppers' favor. The provider's own daily quota is the hard spending cap.
 */
@Component
public class CaptureUsageLimiter {
  /** Why a reading did not use the model. */
  public enum Denial {
    USER_LIMIT,
    GLOBAL_LIMIT,
    PAUSED,
    CIRCUIT_OPEN
  }

  private static final Duration DEFAULT_PAUSE = Duration.ofSeconds(60);
  private static final int MAX_TRACKED_USERS = 10_000;

  private final CaptureProperties.Limits limits;
  private final Clock clock;
  private final Map<UUID, Usage> users = new HashMap<>();
  private Instant globalDay = Instant.EPOCH;
  private int globalCount;
  private Instant pausedUntil = Instant.EPOCH;
  private Instant openUntil = Instant.EPOCH;
  private int consecutiveFailures;

  public CaptureUsageLimiter(CaptureProperties properties, Clock clock) {
    this.limits = properties.limits();
    this.clock = clock;
  }

  private static final class Usage {
    Instant hour = Instant.EPOCH;
    int hourCount;
    Instant day = Instant.EPOCH;
    int dayCount;
  }

  /** Counts one model call for the user, or says why the call must not happen. */
  public synchronized Optional<Denial> tryAcquire(UUID userId) {
    Instant now = Instant.now(clock);
    if (now.isBefore(pausedUntil)) {
      return Optional.of(Denial.PAUSED);
    }
    if (now.isBefore(openUntil)) {
      return Optional.of(Denial.CIRCUIT_OPEN);
    }
    Instant hour = now.truncatedTo(ChronoUnit.HOURS);
    Instant day = now.truncatedTo(ChronoUnit.DAYS);
    if (!day.equals(globalDay)) {
      globalDay = day;
      globalCount = 0;
      if (users.size() > MAX_TRACKED_USERS) {
        users.values().removeIf(usage -> usage.day.isBefore(day));
      }
    }
    Usage usage = users.computeIfAbsent(userId, id -> new Usage());
    if (!usage.hour.equals(hour)) {
      usage.hour = hour;
      usage.hourCount = 0;
    }
    if (!usage.day.equals(day)) {
      usage.day = day;
      usage.dayCount = 0;
    }
    if (usage.hourCount >= limits.userHourly() || usage.dayCount >= limits.userDaily()) {
      return Optional.of(Denial.USER_LIMIT);
    }
    if (globalCount >= limits.globalDaily()) {
      return Optional.of(Denial.GLOBAL_LIMIT);
    }
    usage.hourCount++;
    usage.dayCount++;
    globalCount++;
    return Optional.empty();
  }

  public synchronized void recordSuccess() {
    consecutiveFailures = 0;
  }

  /** A rate limit pauses every call; other failures count toward opening the circuit. */
  public synchronized void recordFailure(Reason reason, Duration retryAfter) {
    Instant now = Instant.now(clock);
    if (reason == Reason.RATE_LIMITED) {
      pausedUntil = now.plus(retryAfter == null ? DEFAULT_PAUSE : retryAfter);
      return;
    }
    consecutiveFailures++;
    if (consecutiveFailures >= limits.failureThreshold()) {
      openUntil = now.plus(limits.openFor());
      consecutiveFailures = 0;
    }
  }
}
