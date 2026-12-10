package dev.johnlee.scatsdemo.events;

import java.time.Instant;

/** A change reported by a simulated controller: mode change, detector fault or alarm. */
public record ControllerEvent(
    String eventId,
    String siteId,
    String regionId,
    Instant eventTime,
    Instant producedAt,
    String kind,
    String modeBefore,
    String modeAfter,
    String detail)
    implements TrafficEvent {

  @Override
  public EventType type() {
    return EventType.CONTROLLER_EVENT;
  }
}
