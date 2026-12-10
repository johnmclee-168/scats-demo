package dev.johnlee.scatsdemo.siteapi.domain;

import java.time.Duration;
import java.time.Instant;

/** A validated query window for hot detector counts: {@code from < to}, at most 48 hours long. */
public record TimeRange(Instant from, Instant to) {

  public static final Duration MAX = Duration.ofHours(48);

  public TimeRange {
    if (from == null || to == null) {
      throw new InvalidRequestException("from", "from and to are required");
    }
    if (!from.isBefore(to)) {
      throw new InvalidRequestException("from", "must be before to");
    }
    if (Duration.between(from, to).compareTo(MAX) > 0) {
      throw new InvalidRequestException("to", "window must not exceed 48 hours");
    }
  }

  /** Validates the aggregation interval: 60 (1 minute) or 900 (15 minutes). */
  public static int interval(Integer seconds) {
    int value = seconds == null ? 60 : seconds;
    if (value != 60 && value != 900) {
      throw new InvalidRequestException("interval", "must be 60 or 900");
    }
    return value;
  }
}
