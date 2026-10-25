package com.mercado.backend.user.application;

import java.math.BigDecimal;
import java.time.Instant;

public record UserProfileView(
    String fullName, String email, BigDecimal defaultBudgetAmount, Instant updatedAt) {}
