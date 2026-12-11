package dev.johnlee.scatsdemo.statusprocessor.app;

import dev.johnlee.scatsdemo.events.EventType;
import dev.johnlee.scatsdemo.events.TrafficEvent;
import dev.johnlee.scatsdemo.events.TrafficEventSerde;
import java.time.Duration;
import org.apache.kafka.common.serialization.Serde;
import org.apache.kafka.common.serialization.Serdes;
import org.apache.kafka.streams.Topology;
import org.apache.kafka.streams.state.KeyValueStore;
import org.apache.kafka.streams.state.StoreBuilder;
import org.apache.kafka.streams.state.Stores;

/**
 * Builds the status topology: the four event topics -> one processor with five state stores
 * (in-memory, backed by changelog topics so state survives restarts).
 */
public final class TopologyFactory {

  private TopologyFactory() {}

  public static Topology build(StatusSink sink, Duration threshold, Duration checkInterval) {
    return build(sink, threshold, checkInterval, new TrafficEventSerde());
  }

  /**
   * Builds the topology with the wire format chosen by SERDE_MODE (local or Glue Schema Registry).
   */
  public static Topology build(
      StatusSink sink, Duration threshold, Duration checkInterval, Serde<TrafficEvent> serde) {
    Topology topology = new Topology();
    topology.addSource(
        "events",
        Serdes.String().deserializer(),
        serde.deserializer(),
        EventType.topics().toArray(String[]::new));
    topology.addProcessor(
        "status", () -> new TrafficProcessor(sink, threshold, checkInterval), "events");
    topology.addStateStore(store(TrafficProcessor.HEARTBEATS, Serdes.Long()), "status");
    topology.addStateStore(store(TrafficProcessor.SITE_REGION, Serdes.String()), "status");
    topology.addStateStore(store(TrafficProcessor.LINK_LOST, Serdes.Long()), "status");
    topology.addStateStore(store(TrafficProcessor.GREEN, Serdes.Double()), "status");
    topology.addStateStore(store(TrafficProcessor.HEALTH, Serdes.String()), "status");
    return topology;
  }

  private static <V> StoreBuilder<KeyValueStore<String, V>> store(
      String name, Serde<V> valueSerde) {
    return Stores.keyValueStoreBuilder(
        Stores.inMemoryKeyValueStore(name), Serdes.String(), valueSerde);
  }
}
