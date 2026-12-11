package dev.johnlee.scatsdemo.events;

import java.time.Instant;

/**
 * Vehicle count and occupancy for one detector over one interval. {@code qualityFlag} was added in
 * schema v2 and is {@code null} for v1 data.
 */
public record DetectorCount(
    String eventId,
    String siteId,
    String regionId,
    Instant eventTime,
    Instant producedAt,
    String detectorId,
    Instant intervalStart,
    int intervalSeconds,
    int volume,
    double occupancyPct,
    String qualityFlag)
    implements TrafficEvent {

  @Override
  public EventType type() {
    return EventType.DETECTOR_COUNT;
  }
}
