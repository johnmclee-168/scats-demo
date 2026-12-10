package dev.johnlee.scatsdemo.events;

import java.time.Instant;

/** One (simplified) signal cycle at a site: cycle length and green ratio of the main movement. */
public record CycleReport(
    String eventId,
    String siteId,
    String regionId,
    Instant eventTime,
    Instant producedAt,
    int cycleSeconds,
    double greenRatio)
    implements TrafficEvent {

  @Override
  public EventType type() {
    return EventType.CYCLE_REPORT;
  }
}
