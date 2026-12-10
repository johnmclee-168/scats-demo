package dev.johnlee.scatsdemo.events;

import java.time.Instant;

/** Liveness signal sent by every site every 5 seconds; {@code sequence} increases per site. */
public record Heartbeat(
    String eventId,
    String siteId,
    String regionId,
    Instant eventTime,
    Instant producedAt,
    long sequence)
    implements TrafficEvent {

  @Override
  public EventType type() {
    return EventType.HEARTBEAT;
  }
}
