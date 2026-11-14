package com.mercado.backend.capture.application;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * How long each stage of one label reading took, in the order the stages first ran. A stage that
 * runs more than once adds up. Used by one request at a time; it holds times only, never what was
 * read.
 */
public final class ReadingTimings {
  private final Map<String, Long> nanos = new LinkedHashMap<>();

  /** Adds the time since {@code startedAt} ({@link System#nanoTime()}) to a stage. */
  public void record(String stage, long startedAt) {
    nanos.merge(stage, System.nanoTime() - startedAt, Long::sum);
  }

  /** Stage durations in milliseconds. */
  public Map<String, Double> millis() {
    Map<String, Double> millis = new LinkedHashMap<>();
    nanos.forEach((stage, duration) -> millis.put(stage, duration / 1_000_000.0));
    return Collections.unmodifiableMap(millis);
  }

  /** A stage's duration in whole milliseconds, or -1 when it did not run. */
  public long wholeMillis(String stage) {
    Long duration = nanos.get(stage);
    return duration == null ? -1 : duration / 1_000_000;
  }
}
