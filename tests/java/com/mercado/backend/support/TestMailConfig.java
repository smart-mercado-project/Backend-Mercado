package com.mercado.backend.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@TestConfiguration
public class TestMailConfig {
  @Bean
  @Primary
  CapturingMailProvider capturingMailProvider() {
    return new CapturingMailProvider();
  }
}
