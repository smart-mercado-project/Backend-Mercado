package com.mercado.backend.history.application;

import com.mercado.backend.common.application.InvalidOperationException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Optional;

/**
 * Resolved purchase-history time window and its immediately preceding period of equal duration.
 *
 * <p>All database and in-memory checks use half-open microsecond-aligned bounds {@code
 * [startInclusive, endExclusive)} and {@code [previousStartInclusive, previousEndExclusive)}, while
 * {@code displayEnd} and {@code previousDisplayEnd} expose user-facing bounds.
 */
public record HistoryPeriod(
    Preset preset,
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
    return YearMonth.from(displayEnd.atZone(ZoneOffset.UTC));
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
   * Resolves a required period for {@code GET /api/purchases/summary}, defaulting to {@code
   * defaultPreset} when neither {@code period} nor explicit dates were supplied.
   */
  public static HistoryPeriod resolveOrDefault(
      String period, String from, String to, Preset defaultPreset, Clock clock) {
    if (period == null && from == null && to == null) {
      return fromPreset(defaultPreset, clock);
    }
    return resolvePresent(period, from, to, clock);
  }

  public static HistoryPeriod fromPreset(Preset preset, Clock clock) {
    Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
    ZonedDateTime endZdt = now.atZone(ZoneOffset.UTC);
    ZonedDateTime startZdt =
        switch (preset) {
          case LAST_7_DAYS -> endZdt.minusDays(7);
          case LAST_30_DAYS -> endZdt.minusDays(30);
          case LAST_3_MONTHS -> endZdt.minusMonths(3);
          case LAST_6_MONTHS -> endZdt.minusMonths(6);
          case LAST_1_YEAR -> endZdt.minusYears(1);
          case CUSTOM -> throw new IllegalArgumentException("CUSTOM requires explicit dates");
        };
    Instant startInclusive = startZdt.toInstant();
    Instant endExclusive = now.plus(1, ChronoUnit.MICROS);
    Duration length = Duration.between(startInclusive, now);
    Instant previousStartInclusive = startInclusive.minus(length);
    return new HistoryPeriod(
        preset,
        startInclusive,
        endExclusive,
        now,
        previousStartInclusive,
        startInclusive,
        startInclusive);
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
    return fromExplicitDates(from.strip(), to.strip());
  }

  private static HistoryPeriod fromExplicitDates(String fromRaw, String toRaw) {
    Instant startInclusive = parseStart(fromRaw);
    ParsedEnd parsedEnd = parseEnd(toRaw);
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
    return new HistoryPeriod(
        Preset.CUSTOM,
        startInclusive,
        parsedEnd.endExclusive(),
        parsedEnd.displayEnd(),
        previousStartInclusive,
        previousEndExclusive,
        previousDisplayEnd);
  }

  private static Instant parseStart(String raw) {
    if (looksLikeLocalDate(raw)) {
      try {
        return LocalDate.parse(raw).atStartOfDay(ZoneOffset.UTC).toInstant();
      } catch (DateTimeParseException exception) {
        throw invalidDate(raw);
      }
    }
    try {
      return OffsetDateTime.parse(raw).toInstant().truncatedTo(ChronoUnit.MICROS);
    } catch (DateTimeParseException exception) {
      throw invalidDate(raw);
    }
  }

  private static ParsedEnd parseEnd(String raw) {
    if (looksLikeLocalDate(raw)) {
      try {
        LocalDate date = LocalDate.parse(raw);
        Instant endExclusive = date.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
        return new ParsedEnd(endExclusive, endExclusive.minus(1, ChronoUnit.MICROS), true);
      } catch (DateTimeParseException exception) {
        throw invalidDate(raw);
      }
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
