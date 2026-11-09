package com.mercado.backend.auth.application;

import java.math.BigDecimal;

public record RegisterUserCommand(
    String fullName,
    String email,
    String password,
    BigDecimal defaultBudgetAmount,
    String acceptedTermsVersion) {}
