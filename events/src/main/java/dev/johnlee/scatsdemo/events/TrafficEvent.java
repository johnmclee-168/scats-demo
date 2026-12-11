package dev.johnlee.scatsdemo.events;

import java.time.Instant;

/**
 * A synthetic traffic event exchanged on the field side. Every event carries the common envelope
 * fields; {@link #siteId()} is the Kafka and Kinesis partition key and {@link #eventId()} the
 * deduplication key (ADR-008).
 */
public sealed interface TrafficEvent
    permits DetectorCount, CycleReport, ControllerEvent, Heartbeat {

  String eventId();

  String siteId();

  String regionId();

  Instant eventTime();

  Instant producedAt();

  EventType type();
}
