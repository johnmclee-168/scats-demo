package dev.johnlee.scatsdemo.events;

import java.util.Arrays;
import java.util.List;

/**
 * The four event types, their Kafka topics and the latest schema version that producers write.
 * Topic names follow {@code scats-demo.<event>.v<major>}; the major only changes for an
 * incompatible schema change (docs/data-model.md).
 */
public enum EventType {
  DETECTOR_COUNT("DetectorCount", "scats-demo.detector-count.v1", 2),
  CYCLE_REPORT("CycleReport", "scats-demo.cycle-report.v1", 1),
  CONTROLLER_EVENT("ControllerEvent", "scats-demo.controller-event.v1", 1),
  HEARTBEAT("Heartbeat", "scats-demo.heartbeat.v1", 1);

  /** Dead-letter topic for unparseable or rejected events. */
  public static final String DLQ_TOPIC = "scats-demo.dlq.v1";

  private final String schemaName;
  private final String topic;
  private final int latestVersion;

  EventType(String schemaName, String topic, int latestVersion) {
    this.schemaName = schemaName;
    this.topic = topic;
    this.latestVersion = latestVersion;
  }

  public String schemaName() {
    return schemaName;
  }

  public String topic() {
    return topic;
  }

  public int latestVersion() {
    return latestVersion;
  }

  /** All event topics, in declaration order. */
  public static List<String> topics() {
    return Arrays.stream(values()).map(EventType::topic).toList();
  }

  /** Resolves the event type for a topic name. */
  public static EventType fromTopic(String topic) {
    return Arrays.stream(values())
        .filter(t -> t.topic.equals(topic))
        .findFirst()
        .orElseThrow(() -> new IllegalArgumentException("Unknown topic: " + topic));
  }
}
