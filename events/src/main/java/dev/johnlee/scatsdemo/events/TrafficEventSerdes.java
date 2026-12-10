package dev.johnlee.scatsdemo.events;

import org.apache.kafka.common.serialization.Serde;

/**
 * Chooses the wire format from {@code SERDE_MODE}: {@code local} (schemas from /schemas/avro, no
 * registry; local runs and e2e tests) or {@code glue} (AWS Glue Schema Registry; the AWS demo).
 */
public final class TrafficEventSerdes {

  private TrafficEventSerdes() {}

  public static Serde<TrafficEvent> forMode(String mode, String region, String registryName) {
    return switch (mode == null ? "local" : mode.trim().toLowerCase()) {
      case "local" -> new TrafficEventSerde();
      case "glue" -> new GlueTrafficEventSerde(region, registryName);
      default ->
          throw new IllegalArgumentException("SERDE_MODE must be local or glue, got " + mode);
    };
  }
}
