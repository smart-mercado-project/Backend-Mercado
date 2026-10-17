package com.mercado.backend.user.application;

import java.math.BigDecimal;

public record UpdateUserCommand(
    String fullName, boolean defaultBudgetProvided, BigDecimal defaultBudgetAmount) {}
