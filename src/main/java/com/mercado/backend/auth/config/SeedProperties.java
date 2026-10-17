package com.mercado.backend.auth.config;

import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.seed")
public record SeedProperties(
    String firstName,
    String lastName,
    String email,
    String password,
    BigDecimal defaultBudgetAmount) {}
