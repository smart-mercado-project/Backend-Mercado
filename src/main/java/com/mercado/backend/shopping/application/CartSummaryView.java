package com.mercado.backend.shopping.application;

import java.math.BigDecimal;

/**
 * Derived totals of the active cart lines.
 *
 * @param remainingAmount budget minus total; negative when over budget; null without a budget
 * @param budgetUsedPercent total as a rounded percentage of the budget; null without a positive
 *     budget
 */
public record CartSummaryView(
    int itemCount,
    BigDecimal totalAmount,
    BigDecimal remainingAmount,
    Integer budgetUsedPercent,
    boolean overBudget) {}
