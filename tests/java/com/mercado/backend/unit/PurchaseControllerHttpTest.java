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
import com.mercado.backend.history.application.PurchaseSpendingSeriesService;
import com.mercado.backend.history.application.PurchaseSpendingSeriesView;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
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
  private PurchaseSpendingSeriesService spendingSeries;
  private MockMvc mvc;

  @BeforeEach
  void setUp() {
    completion = mock(PurchaseCompletionService.class);
    purchases = mock(PurchaseQueryService.class);
    summaries = mock(PurchaseHistorySummaryService.class);
    spendingSeries = mock(PurchaseSpendingSeriesService.class);
    mvc =
        MockMvcBuilders.standaloneSetup(
                new PurchaseController(
                    completion, purchases, summaries, spendingSeries, new HistoryApiMapper()))
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
            .setControllerAdvice(new ApiExceptionHandler())
            .build();
  }

  @AfterEach
  void tearDown() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void routesSummaryAndSpendingSeriesEndpointsBeforePathVariable() throws Exception {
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
                Instant.parse("2026-09-28T03:00:00Z"),
                Instant.parse("2026-10-28T02:59:59.999999Z"),
                Instant.parse("2026-08-29T03:00:00Z"),
                Instant.parse("2026-09-28T02:59:59.999999Z")),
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

    PurchaseSpendingSeriesView seriesView =
        new PurchaseSpendingSeriesView(
            LocalDate.of(2026, 8, 11),
            LocalDate.of(2026, 11, 10),
            "America/Recife",
            PurchaseSpendingSeriesView.Granularity.WEEK,
            "BRL",
            true,
            new BigDecimal("1832.40"),
            new BigDecimal("140.95"),
            List.of(
                new PurchaseSpendingSeriesView.Bucket(
                    LocalDate.of(2026, 8, 11),
                    LocalDate.of(2026, 8, 16),
                    true,
                    new BigDecimal("210.30"),
                    2)));

    when(spendingSeries.series(eq(userId), eq("3M"), isNull(), isNull())).thenReturn(seriesView);

    mvc.perform(get("/api/purchases/spending-series?period=3M"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.from").value("2026-08-11"))
        .andExpect(jsonPath("$.to").value("2026-11-10"))
        .andExpect(jsonPath("$.timeZone").value("America/Recife"))
        .andExpect(jsonPath("$.granularity").value("WEEK"))
        .andExpect(jsonPath("$.currency").value("BRL"))
        .andExpect(jsonPath("$.enoughData").value(true))
        .andExpect(jsonPath("$.totalSpent").value("1832.40"))
        .andExpect(jsonPath("$.averagePerBucket").value("140.95"))
        .andExpect(jsonPath("$.buckets[0].start").value("2026-08-11"))
        .andExpect(jsonPath("$.buckets[0].end").value("2026-08-16"))
        .andExpect(jsonPath("$.buckets[0].partial").value(true))
        .andExpect(jsonPath("$.buckets[0].totalSpent").value("210.30"))
        .andExpect(jsonPath("$.buckets[0].purchaseCount").value(2));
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
    when(spendingSeries.series(eq(userId), isNull(), eq("2020-01-01"), eq("2026-01-01")))
        .thenThrow(
            new InvalidOperationException(
                "INVALID_PERIOD",
                "Invalid period",
                "The requested date range produces more than 60 buckets."));
    when(purchases.get(eq(userId), eq(foreignPurchaseId)))
        .thenThrow(new PurchaseNotFoundException());

    mvc.perform(get("/api/purchases/summary?period=2W"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_PERIOD"));

    mvc.perform(get("/api/purchases/spending-series?from=2020-01-01&to=2026-01-01"))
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
