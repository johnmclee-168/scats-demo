package dev.johnlee.scatsdemo.events;

import org.apache.kafka.common.serialization.Deserializer;
import org.apache.kafka.common.serialization.Serde;
import org.apache.kafka.common.serialization.Serializer;

/**
 * Kafka serde for traffic events in {@code SERDE_MODE=local}. The event type is resolved from the
 * topic name, so one serde instance serves all four topics.
 */
public final class TrafficEventSerde implements Serde<TrafficEvent> {

  private final LocalAvroCodec codec = new LocalAvroCodec();

  @Override
  public Serializer<TrafficEvent> serializer() {
    return (topic, event) -> event == null ? null : codec.encode(event);
  }

  @Override
  public Deserializer<TrafficEvent> deserializer() {
    return (topic, bytes) -> bytes == null ? null : codec.decode(EventType.fromTopic(topic), bytes);
  }
}
