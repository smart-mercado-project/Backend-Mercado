package com.mercado.backend.support;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.atomic.AtomicReference;

/** Real time plus an offset that tests can move forward. */
public class AdjustableClock extends Clock {
  private final AtomicReference<Duration> offset;
  private final ZoneId zone;

  public AdjustableClock(ZoneId zone) {
    this(new AtomicReference<>(Duration.ZERO), zone);
  }

  private AdjustableClock(AtomicReference<Duration> offset, ZoneId zone) {
    this.offset = offset;
    this.zone = zone;
  }

  public void advance(Duration duration) {
    offset.updateAndGet(current -> current.plus(duration));
  }

  @Override
  public ZoneId getZone() {
    return zone;
  }

  @Override
  public Clock withZone(ZoneId zone) {
    return new AdjustableClock(offset, zone);
  }

  @Override
  public Instant instant() {
    return Instant.now().plus(offset.get()).truncatedTo(ChronoUnit.MICROS);
  }
}
