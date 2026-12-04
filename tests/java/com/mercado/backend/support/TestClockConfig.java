package com.mercado.backend.support;

import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@TestConfiguration
public class TestClockConfig {
  @Bean
  @Primary
  AdjustableClock adjustableClock(@Value("${app.time-zone:America/Recife}") String timeZone) {
    return new AdjustableClock(ZoneId.of(timeZone));
  }
}
