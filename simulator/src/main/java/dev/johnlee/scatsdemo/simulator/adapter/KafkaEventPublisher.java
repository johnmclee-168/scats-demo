package dev.johnlee.scatsdemo.simulator.adapter;

import dev.johnlee.scatsdemo.events.TrafficEvent;
import dev.johnlee.scatsdemo.simulator.app.EventPublisher;
import java.util.List;
import org.apache.kafka.clients.producer.Producer;
import org.apache.kafka.clients.producer.ProducerRecord;

/** Publishes events to their topic, keyed by siteId (per-site ordering), and flushes each batch. */
public class KafkaEventPublisher implements EventPublisher {

  private final Producer<String, TrafficEvent> producer;

  public KafkaEventPublisher(Producer<String, TrafficEvent> producer) {
    this.producer = producer;
  }

  @Override
  public void publish(List<? extends TrafficEvent> events) {
    for (TrafficEvent e : events) {
      producer.send(new ProducerRecord<>(e.type().topic(), e.siteId(), e));
    }
    producer.flush();
  }
}
