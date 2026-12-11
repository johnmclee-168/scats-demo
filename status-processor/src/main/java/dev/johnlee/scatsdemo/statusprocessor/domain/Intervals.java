package dev.johnlee.scatsdemo.statusprocessor.domain;

import java.time.Instant;

/** Interval arithmetic for aggregation buckets (UTC). */
public final class Intervals {

  public static final int FIFTEEN_MINUTES = 900;

  private Intervals() {}

  /** Start of the 15-minute bucket that contains {@code t}. */
  public static Instant fifteenMinuteStart(Instant t) {
    long s = t.getEpochSecond();
    return Instant.ofEpochSecond(s - Math.floorMod(s, FIFTEEN_MINUTES));
  }

  /** True when the last heartbeat is older than the threshold at {@code nowMs}. */
  public static boolean linkLost(long lastSeenMs, long nowMs, long thresholdMs) {
    return nowMs - lastSeenMs > thresholdMs;
  }
}
