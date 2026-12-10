package dev.johnlee.scatsdemo.simulator.domain;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.SplittableRandom;

/**
 * Deterministic synthetic traffic: vehicles per minute and occupancy for a detector and minute,
 * from a daily profile (AM and PM peaks, Sydney time) plus seeded noise. The same seed, detector
 * and minute always give the same values, so runs are repeatable. Not a real traffic model.
 */
public final class TrafficModel {

  static final ZoneId SYDNEY = ZoneId.of("Australia/Sydney");
  private final long seed;

  public TrafficModel(long seed) {
    this.seed = seed;
  }

  /** Relative demand 0.15..1.0 by time of day: peaks around 08:15 and 17:30 local time. */
  public static double profile(Instant minute) {
    ZonedDateTime t = minute.atZone(SYDNEY);
    double h = t.getHour() + t.getMinute() / 60.0;
    double am = Math.exp(-Math.pow((h - 8.25) / 1.3, 2));
    double pm = Math.exp(-Math.pow((h - 17.5) / 1.6, 2));
    double day = h >= 6 && h <= 21 ? 0.35 : 0.0;
    return Math.min(1.0, 0.15 + day + 0.55 * Math.max(am, pm));
  }

  /** A reading for one detector and one minute. */
  public record Reading(int volume, double occupancyPct) {}

  public Reading reading(String detectorId, Instant minute, boolean strategic) {
    SplittableRandom r =
        new SplittableRandom(seed ^ detectorId.hashCode() * 31L ^ minute.getEpochSecond());
    double demand = profile(minute) * (strategic ? 1.0 : 0.7);
    int capacityPerMinute = 30;
    int volume = (int) Math.round(capacityPerMinute * demand * (0.85 + 0.3 * r.nextDouble()));
    double occupancy =
        Math.min(95.0, 4.0 + 70.0 * Math.pow(demand, 1.6) * (0.9 + 0.2 * r.nextDouble()));
    return new Reading(Math.max(0, volume), Math.round(occupancy * 100.0) / 100.0);
  }

  /** Green ratio for a site's main movement in this minute: busier periods get more green. */
  public double greenRatio(String siteId, Instant minute) {
    SplittableRandom r =
        new SplittableRandom(seed ^ siteId.hashCode() ^ minute.getEpochSecond() * 7L);
    double g = 0.40 + 0.15 * profile(minute) + 0.05 * (r.nextDouble() - 0.5);
    return Math.round(g * 1000.0) / 1000.0;
  }

  /** Cycle length in seconds: longer when busier (60..140 s). */
  public int cycleSeconds(Instant minute) {
    return (int) Math.round(60 + 80 * profile(minute));
  }
}
