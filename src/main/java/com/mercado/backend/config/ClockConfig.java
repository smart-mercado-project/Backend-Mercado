package com.mercado.backend.config;

import java.time.Clock;
import java.time.Duration;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ClockConfig {
  /**
   * Application clock with microsecond ticks, the precision PostgreSQL stores, so a timestamp
   * returned right after an insert matches the value read back on a later query. Uses the
   * configured application time zone (defaulting to {@code America/Recife}) so local calendar-day
   * history windows and spending series match the shopper's local day.
   */
  @Bean
  Clock clock(@Value("${app.time-zone:America/Recife}") String timeZone) {
    return Clock.tick(Clock.system(ZoneId.of(timeZone)), Duration.ofNanos(1_000));
  }
}
