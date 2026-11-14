package com.mercado.backend.unit;

import static org.assertj.core.api.Assertions.assertThat;

import com.mercado.backend.capture.application.CaptureProperties;
import com.mercado.backend.capture.application.CaptureUsageLimiter;
import com.mercado.backend.capture.application.CaptureUsageLimiter.Denial;
import com.mercado.backend.capture.application.port.InterpreterUnavailableException.Reason;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CaptureUsageLimiterTest {
  private final MovableClock clock = new MovableClock(Instant.parse("2026-10-27T10:15:00Z"));

  @Test
  void limitsEachShopperPerHourAndPerDay() {
    CaptureUsageLimiter limiter = limiter(2, 3, 100);
    UUID shopper = UUID.randomUUID();

    assertThat(limiter.tryAcquire(shopper)).isEmpty();
    assertThat(limiter.tryAcquire(shopper)).isEmpty();
    assertThat(limiter.tryAcquire(shopper)).contains(Denial.USER_LIMIT);
    assertThat(limiter.tryAcquire(UUID.randomUUID())).as("another shopper").isEmpty();

    clock.advance(Duration.ofHours(1));
    assertThat(limiter.tryAcquire(shopper)).isEmpty();
    assertThat(limiter.tryAcquire(shopper)).as("daily limit").contains(Denial.USER_LIMIT);

    clock.advance(Duration.ofDays(1));
    assertThat(limiter.tryAcquire(shopper)).isEmpty();
  }

  @Test
  void limitsEveryoneTogetherPerDay() {
    CaptureUsageLimiter limiter = limiter(10, 10, 2);

    assertThat(limiter.tryAcquire(UUID.randomUUID())).isEmpty();
    assertThat(limiter.tryAcquire(UUID.randomUUID())).isEmpty();
    assertThat(limiter.tryAcquire(UUID.randomUUID())).contains(Denial.GLOBAL_LIMIT);

    clock.advance(Duration.ofDays(1));
    assertThat(limiter.tryAcquire(UUID.randomUUID())).isEmpty();
  }

  @Test
  void aRateLimitPausesEveryCallForTheRequestedTime() {
    CaptureUsageLimiter limiter = limiter(10, 10, 100);
    limiter.recordFailure(Reason.RATE_LIMITED, Duration.ofSeconds(30));

    assertThat(limiter.tryAcquire(UUID.randomUUID())).contains(Denial.PAUSED);
    clock.advance(Duration.ofSeconds(31));
    assertThat(limiter.tryAcquire(UUID.randomUUID())).isEmpty();

    limiter.recordFailure(Reason.RATE_LIMITED, null);
    clock.advance(Duration.ofSeconds(59));
    assertThat(limiter.tryAcquire(UUID.randomUUID())).as("default pause").contains(Denial.PAUSED);
  }

  @Test
  void consecutiveFailuresOpenTheCircuitAndASuccessResetsTheCount() {
    CaptureUsageLimiter limiter = limiter(10, 10, 100);
    limiter.recordFailure(Reason.TIMEOUT, null);
    limiter.recordFailure(Reason.TIMEOUT, null);
    limiter.recordSuccess();
    limiter.recordFailure(Reason.TIMEOUT, null);
    limiter.recordFailure(Reason.HTTP_ERROR, null);
    assertThat(limiter.tryAcquire(UUID.randomUUID())).isEmpty();

    limiter.recordFailure(Reason.INVALID_OUTPUT, null);
    assertThat(limiter.tryAcquire(UUID.randomUUID())).contains(Denial.CIRCUIT_OPEN);
    clock.advance(Duration.ofSeconds(61));
    assertThat(limiter.tryAcquire(UUID.randomUUID())).isEmpty();
  }

  private CaptureUsageLimiter limiter(int hourly, int daily, int global) {
    return new CaptureUsageLimiter(
        new CaptureProperties(
            "llm",
            new CaptureProperties.Limits(hourly, daily, global, 3, Duration.ofSeconds(60)),
            Duration.ofSeconds(2),
            true),
        clock);
  }

  private static final class MovableClock extends Clock {
    private Instant now;

    MovableClock(Instant now) {
      this.now = now;
    }

    void advance(Duration duration) {
      now = now.plus(duration);
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }

    @Override
    public Instant instant() {
      return now;
    }
  }
}
