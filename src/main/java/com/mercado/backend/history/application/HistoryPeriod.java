package com.mercado.backend.history.application;

import com.mercado.backend.common.application.InvalidOperationException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Optional;

/**
 * Resolved purchase-history time window and its immediately preceding period of equal duration,
 * aligned to the configured application time zone (defaulting to {@code America/Recife}).
 *
 * <p>All database and in-memory checks use half-open microsecond-aligned bounds {@code
 * [startInclusive, endExclusive)} and {@code [previousStartInclusive, previousEndExclusive)}, while
 * {@code displayEnd} and {@code previousDisplayEnd} expose user-facing bounds and {@code fromDate}
 * / {@code toDate} expose the local calendar dates in {@code timeZone}.
 */
public record HistoryPeriod(
    Preset preset,
    LocalDate fromDate,
    LocalDate toDate,
    ZoneId timeZone,
    Instant startInclusive,
    Instant endExclusive,
    Instant displayEnd,
    Instant previousStartInclusive,
    Instant previousEndExclusive,
    Instant previousDisplayEnd) {

  public enum Preset {
    LAST_7_DAYS("7D"),
    LAST_30_DAYS("30D"),
    LAST_3_MONTHS("3M"),
    LAST_6_MONTHS("6M"),
    LAST_1_YEAR("1Y"),
    CUSTOM("CUSTOM");

    private final String code;

    Preset(String code) {
      this.code = code;
    }

    public String code() {
      return code;
    }

    static Preset parsePreset(String raw) {
      String normalized = raw.strip().toUpperCase(Locale.ROOT);
      return switch (normalized) {
        case "7D", "7_DAYS" -> LAST_7_DAYS;
        case "30D", "30_DAYS" -> LAST_30_DAYS;
        case "3M", "3_MONTHS" -> LAST_3_MONTHS;
        case "6M", "6_MONTHS" -> LAST_6_MONTHS;
        case "1Y", "1_YEAR" -> LAST_1_YEAR;
        default ->
            throw invalidPeriod(
                "Unsupported period '"
                    + raw.strip()
                    + "'. Supported values are 7D, 30D, 3M, 6M, and 1Y.");
      };
    }
  }

  public boolean contains(Instant instant) {
    return !instant.isBefore(startInclusive) && instant.isBefore(endExclusive);
  }

  public boolean previousContains(Instant instant) {
    return !instant.isBefore(previousStartInclusive) && instant.isBefore(previousEndExclusive);
  }

  public YearMonth anchorMonth() {
    return YearMonth.from(toDate);
  }

  /**
   * Resolves an optional filter for {@code GET /api/purchases}: returns empty when neither {@code
   * period} nor explicit dates were requested.
   */
  public static Optional<HistoryPeriod> resolveOptional(
      String period, String from, String to, Clock clock) {
    if (period == null && from == null && to == null) {
      return Optional.empty();
    }
    return Optional.of(resolvePresent(period, from, to, clock));
  }

  /**
   * Resolves a required period for {@code GET /api/purchases/summary} and {@code GET
   * /api/purchases/spending-series}, defaulting to {@code defaultPreset} when neither {@code
   * period} nor explicit dates were supplied.
   */
  public static HistoryPeriod resolveOrDefault(
      String period, String from, String to, Preset defaultPreset, Clock clock) {
    if (period == null && from == null && to == null) {
      return fromPreset(defaultPreset, clock);
    }
    return resolvePresent(period, from, to, clock);
  }

  public static HistoryPeriod fromPreset(Preset preset, Clock clock) {
    ZoneId zone = clock.getZone();
    LocalDate toDate = Instant.now(clock).atZone(zone).toLocalDate();
    LocalDate fromDate =
        switch (preset) {
          case LAST_7_DAYS -> toDate.minusDays(6);
          case LAST_30_DAYS -> toDate.minusDays(29);
          case LAST_3_MONTHS -> toDate.minusMonths(3).plusDays(1);
          case LAST_6_MONTHS -> toDate.minusMonths(6).plusDays(1);
          case LAST_1_YEAR -> toDate.minusYears(1).plusDays(1);
          case CUSTOM -> throw new IllegalArgumentException("CUSTOM requires explicit dates");
        };
    return fromLocalDateRange(preset, fromDate, toDate, zone);
  }

  private static HistoryPeriod fromLocalDateRange(
      Preset preset, LocalDate fromDate, LocalDate toDate, ZoneId zone) {
    if (fromDate.isAfter(toDate)) {
      throw invalidPeriod("`from` must not be after `to`.");
    }
    Instant startInclusive = fromDate.atStartOfDay(zone).toInstant();
    Instant endExclusive = toDate.plusDays(1).atStartOfDay(zone).toInstant();
    Instant displayEnd = endExclusive.minus(1, ChronoUnit.MICROS);
    long days = ChronoUnit.DAYS.between(fromDate, toDate) + 1;
    LocalDate previousFromDate = fromDate.minusDays(days);
    Instant previousStartInclusive = previousFromDate.atStartOfDay(zone).toInstant();
    Instant previousEndExclusive = startInclusive;
    Instant previousDisplayEnd = previousEndExclusive.minus(1, ChronoUnit.MICROS);
    return new HistoryPeriod(
        preset,
        fromDate,
        toDate,
        zone,
        startInclusive,
        endExclusive,
        displayEnd,
        previousStartInclusive,
        previousEndExclusive,
        previousDisplayEnd);
  }

  private static HistoryPeriod resolvePresent(String period, String from, String to, Clock clock) {
    if (period != null && (from != null || to != null)) {
      throw invalidPeriod("Specify either `period` or explicit `from` and `to` dates, not both.");
    }
    if (period != null) {
      if (period.isBlank()) {
        throw invalidPeriod("Supported periods are 7D, 30D, 3M, 6M, and 1Y.");
      }
      return fromPreset(Preset.parsePreset(period), clock);
    }
    if (from == null || to == null || from.isBlank() || to.isBlank()) {
      throw invalidPeriod("Both `from` and `to` are required when filtering by explicit dates.");
    }
    return fromExplicitDates(from.strip(), to.strip(), clock.getZone());
  }

  private static HistoryPeriod fromExplicitDates(String fromRaw, String toRaw, ZoneId zone) {
    if (looksLikeLocalDate(fromRaw) && looksLikeLocalDate(toRaw)) {
      LocalDate fromDate = parseLocalDate(fromRaw);
      LocalDate toDate = parseLocalDate(toRaw);
      return fromLocalDateRange(Preset.CUSTOM, fromDate, toDate, zone);
    }
    Instant startInclusive = parseStart(fromRaw, zone);
    ParsedEnd parsedEnd = parseEnd(toRaw, zone);
    if (startInclusive.isAfter(parsedEnd.displayEnd())
        || !startInclusive.isBefore(parsedEnd.endExclusive())) {
      throw invalidPeriod("`from` must not be after `to`.");
    }
    Duration length =
        parsedEnd.calendarDate()
            ? Duration.between(startInclusive, parsedEnd.endExclusive())
            : Duration.between(startInclusive, parsedEnd.displayEnd());
    boolean zeroInstantSpan = length.isZero();
    if (zeroInstantSpan) {
      length = Duration.of(1, ChronoUnit.MICROS);
    }
    Instant previousStartInclusive = startInclusive.minus(length);
    Instant previousEndExclusive = startInclusive;
    Instant previousDisplayEnd =
        parsedEnd.calendarDate() || zeroInstantSpan
            ? previousEndExclusive.minus(1, ChronoUnit.MICROS)
            : previousEndExclusive;
    LocalDate fromDate = startInclusive.atZone(zone).toLocalDate();
    LocalDate toDate = parsedEnd.displayEnd().atZone(zone).toLocalDate();
    return new HistoryPeriod(
        Preset.CUSTOM,
        fromDate,
        toDate,
        zone,
        startInclusive,
        parsedEnd.endExclusive(),
        parsedEnd.displayEnd(),
        previousStartInclusive,
        previousEndExclusive,
        previousDisplayEnd);
  }

  private static LocalDate parseLocalDate(String raw) {
    try {
      return LocalDate.parse(raw);
    } catch (DateTimeParseException exception) {
      throw invalidDate(raw);
    }
  }

  private static Instant parseStart(String raw, ZoneId zone) {
    if (looksLikeLocalDate(raw)) {
      return parseLocalDate(raw).atStartOfDay(zone).toInstant();
    }
    try {
      return OffsetDateTime.parse(raw).toInstant().truncatedTo(ChronoUnit.MICROS);
    } catch (DateTimeParseException exception) {
      throw invalidDate(raw);
    }
  }

  private static ParsedEnd parseEnd(String raw, ZoneId zone) {
    if (looksLikeLocalDate(raw)) {
      LocalDate date = parseLocalDate(raw);
      Instant endExclusive = date.plusDays(1).atStartOfDay(zone).toInstant();
      return new ParsedEnd(endExclusive, endExclusive.minus(1, ChronoUnit.MICROS), true);
    }
    try {
      Instant endInclusive = OffsetDateTime.parse(raw).toInstant().truncatedTo(ChronoUnit.MICROS);
      return new ParsedEnd(endInclusive.plus(1, ChronoUnit.MICROS), endInclusive, false);
    } catch (DateTimeParseException exception) {
      throw invalidDate(raw);
    }
  }

  private static boolean looksLikeLocalDate(String raw) {
    return raw.length() == 10 && raw.charAt(4) == '-' && raw.charAt(7) == '-';
  }

  private static InvalidOperationException invalidDate(String raw) {
    return invalidPeriod(
        "Invalid date '"
            + raw
            + "'. Expected an ISO-8601 date (YYYY-MM-DD) or timestamp (e.g. 2026-10-01T00:00:00Z).");
  }

  private static InvalidOperationException invalidPeriod(String message) {
    return new InvalidOperationException("INVALID_PERIOD", "Invalid period", message);
  }

  private record ParsedEnd(Instant endExclusive, Instant displayEnd, boolean calendarDate) {}
}
