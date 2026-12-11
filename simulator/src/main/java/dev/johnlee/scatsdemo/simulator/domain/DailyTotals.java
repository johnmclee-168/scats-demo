package dev.johnlee.scatsdemo.simulator.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Accumulates what the simulator actually produced (each reading once, never duplicates) into
 * 15-minute totals per detector, and renders the daily file per region (UTC day). The file is the
 * authoritative record the data lake reconciles the stream against.
 */
public final class DailyTotals {

  public static final String HEADER =
      "region_id,site_id,detector_id,interval_start,interval_seconds,volume,occupancy_pct";

  /** Key: date -> region -> "detector|intervalStart" -> totals. */
  private final Map<LocalDate, Map<String, Map<String, Total>>> days = new ConcurrentHashMap<>();

  static final class Total {
    final String siteId;
    long volume;
    double occupancySum;
    int samples;

    Total(String siteId) {
      this.siteId = siteId;
    }
  }

  public synchronized void add(
      String regionId,
      String siteId,
      String detectorId,
      Instant minute,
      int volume,
      double occupancy) {
    Instant bucket =
        minute
            .truncatedTo(ChronoUnit.HOURS)
            .plus(minute.atZone(ZoneOffset.UTC).getMinute() / 15 * 15L, ChronoUnit.MINUTES);
    LocalDate date = LocalDate.ofInstant(minute, ZoneOffset.UTC);
    Total t =
        days.computeIfAbsent(date, d -> new ConcurrentHashMap<>())
            .computeIfAbsent(regionId, r -> new TreeMap<>())
            .computeIfAbsent(detectorId + "|" + bucket, k -> new Total(siteId));
    t.volume += volume;
    t.occupancySum += occupancy;
    t.samples++;
  }

  /** CSV lines (header first) for a region and UTC date, ordered by detector and interval. */
  public synchronized List<String> csv(String regionId, LocalDate date) {
    List<String> lines = new ArrayList<>();
    lines.add(HEADER);
    Map<String, Total> totals = days.getOrDefault(date, Map.of()).getOrDefault(regionId, Map.of());
    totals.forEach(
        (key, t) -> {
          String[] parts = key.split("\\|");
          lines.add(
              String.join(
                  ",",
                  regionId,
                  t.siteId,
                  parts[0],
                  parts[1],
                  "900",
                  Long.toString(t.volume),
                  String.format(java.util.Locale.ROOT, "%.2f", t.occupancySum / t.samples)));
        });
    return lines;
  }

  public synchronized java.util.Set<String> regions(LocalDate date) {
    return java.util.Set.copyOf(days.getOrDefault(date, Map.of()).keySet());
  }

  /** Drops days before {@code keepFrom} to bound memory. */
  public synchronized void forgetBefore(LocalDate keepFrom) {
    days.keySet().removeIf(d -> d.isBefore(keepFrom));
  }
}
