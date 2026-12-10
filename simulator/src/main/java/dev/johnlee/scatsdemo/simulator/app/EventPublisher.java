package dev.johnlee.scatsdemo.simulator.app;

import dev.johnlee.scatsdemo.events.TrafficEvent;
import java.util.List;

/** Port: publishes events to the field event bus (Kafka), keyed by siteId. */
public interface EventPublisher {

  void publish(List<? extends TrafficEvent> events);
}
