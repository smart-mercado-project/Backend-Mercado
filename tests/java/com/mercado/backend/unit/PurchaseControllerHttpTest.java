package com.mercado.backend.unit;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mercado.backend.common.api.ApiExceptionHandler;
import com.mercado.backend.common.application.InvalidOperationException;
import com.mercado.backend.history.api.HistoryApiMapper;
import com.mercado.backend.history.api.PurchaseController;
import com.mercado.backend.history.application.PurchaseCompletionService;
import com.mercado.backend.history.application.PurchaseHistorySummaryService;
import com.mercado.backend.history.application.PurchaseHistorySummaryView;
import com.mercado.backend.history.application.PurchaseNotFoundException;
import com.mercado.backend.history.application.PurchaseQueryService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class PurchaseControllerHttpTest {
  private PurchaseCompletionService completion;
  private PurchaseQueryService purchases;
  private PurchaseHistorySummaryService summaries;
  private MockMvc mvc;

  @BeforeEach
  void setUp() {
    completion = mock(PurchaseCompletionService.class);
    purchases = mock(PurchaseQueryService.class);
    summaries = mock(PurchaseHistorySummaryService.class);
    mvc =
        MockMvcBuilders.standaloneSetup(
                new PurchaseController(completion, purchases, summaries, new HistoryApiMapper()))
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
            .setControllerAdvice(new ApiExceptionHandler())
            .build();
  }

  @AfterEach
  void tearDown() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void routesSummaryEndpointBeforePathVariableAndReturnsSummaryContract() throws Exception {
    UUID userId = authenticate();
    PurchaseHistorySummaryView.PeriodChange zeroChange =
        new PurchaseHistorySummaryView.PeriodChange(
            new BigDecimal("0.00"),
            new BigDecimal("0.00"),
            new BigDecimal("0.00"),
            null,
            PurchaseHistorySummaryView.ChangeDirection.UNCHANGED);
    PurchaseHistorySummaryView emptyView =
        new PurchaseHistorySummaryView(
            new PurchaseHistorySummaryView.PeriodWindow(
                "30D",
                Instant.parse("2026-09-27T12:00:00Z"),
                Instant.parse("2026-10-27T12:00:00Z"),
                Instant.parse("2026-08-28T12:00:00Z"),
                Instant.parse("2026-09-27T12:00:00Z")),
            "BRL",
            new BigDecimal("0.00"),
            new BigDecimal("0.00"),
            0,
            0,
            zeroChange,
            List.of(
                new PurchaseHistorySummaryView.MonthlySpend(
                    "2026-10", new BigDecimal("0.00"), 0, 0)),
            new PurchaseHistorySummaryView.Insights(zeroChange, List.of(), null));

    when(summaries.summarize(eq(userId), isNull(), isNull(), isNull())).thenReturn(emptyView);

    mvc.perform(get("/api/purchases/summary"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.period.preset").value("30D"))
        .andExpect(jsonPath("$.totalSpent").value("0.00"))
        .andExpect(jsonPath("$.averagePerPurchase").value("0.00"))
        .andExpect(jsonPath("$.purchaseCount").value(0))
        .andExpect(jsonPath("$.totalItems").value(0))
        .andExpect(jsonPath("$.monthlySeries[0].month").value("2026-10"))
        .andExpect(jsonPath("$.monthlySeries[0].totalSpent").value("0.00"));
  }

  @Test
  void mapsInvalidPeriodTo400AndMissingOrForeignPurchaseTo404() throws Exception {
    UUID userId = authenticate();
    UUID foreignPurchaseId = UUID.randomUUID();

    when(summaries.summarize(eq(userId), eq("2W"), isNull(), isNull()))
        .thenThrow(
            new InvalidOperationException(
                "INVALID_PERIOD",
                "Invalid period",
                "Supported periods are 7D, 30D, 3M, 6M, and 1Y."));
    when(purchases.get(eq(userId), eq(foreignPurchaseId)))
        .thenThrow(new PurchaseNotFoundException());

    mvc.perform(get("/api/purchases/summary?period=2W"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_PERIOD"));

    mvc.perform(get("/api/purchases/" + foreignPurchaseId))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("PURCHASE_NOT_FOUND"));
  }

  private static UUID authenticate() {
    UUID userId = UUID.randomUUID();
    Jwt jwt =
        Jwt.withTokenValue("test-token").header("alg", "HS256").subject(userId.toString()).build();
    SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    return userId;
  }
}
