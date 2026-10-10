package com.mercado.backend.config;

import java.time.Clock;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ClockConfig {
  /**
   * UTC clock with microsecond ticks, the precision PostgreSQL stores, so a timestamp returned
   * right after a write equals the one returned when the record is read again.
   */
  @Bean
  Clock clock() {
    return Clock.tick(Clock.systemUTC(), Duration.ofNanos(1_000));
  }
}
