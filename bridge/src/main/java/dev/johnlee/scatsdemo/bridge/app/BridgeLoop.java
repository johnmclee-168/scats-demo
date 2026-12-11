package dev.johnlee.scatsdemo.bridge.app;

import dev.johnlee.scatsdemo.events.TrafficEvent;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Poll -> forward -> commit. Offsets are committed synchronously only after the whole batch was
 * accepted by Kinesis; on failure the consumer seeks back to the batch start and tries again.
 */
public class BridgeLoop implements Runnable {

  private static final Logger log = LoggerFactory.getLogger(BridgeLoop.class);

  private final Consumer<String, TrafficEvent> consumer;
  private final Forwarder forwarder;
  private final List<String> topics;
  private final Duration pollTimeout;
  private final AtomicBoolean running = new AtomicBoolean(true);
  private volatile long forwarded;

  public BridgeLoop(
      Consumer<String, TrafficEvent> consumer,
      Forwarder forwarder,
      List<String> topics,
      Duration pollTimeout) {
    this.consumer = consumer;
    this.forwarder = forwarder;
    this.topics = topics;
    this.pollTimeout = pollTimeout;
  }

  @Override
  public void run() {
    consumer.subscribe(topics);
    try {
      while (running.get()) {
        pollOnce();
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    } finally {
      consumer.close();
    }
  }

  /** One poll-forward-commit cycle; returns the number of events forwarded and committed. */
  public int pollOnce() throws InterruptedException {
    ConsumerRecords<String, TrafficEvent> batch = consumer.poll(pollTimeout);
    if (batch.isEmpty()) {
      return 0;
    }
    List<TrafficEvent> events = new ArrayList<>(batch.count());
    for (ConsumerRecord<String, TrafficEvent> r : batch) {
      if (r.value() != null) {
        events.add(r.value());
      }
    }
    if (forwarder.forward(events)) {
      consumer.commitSync();
      forwarded += events.size();
      return events.size();
    }
    log.error("batch of {} events not accepted by Kinesis; rewinding to retry", events.size());
    batch.partitions().forEach(p -> consumer.seek(p, batch.records(p).getFirst().offset()));
    return 0;
  }

  public void stop() {
    running.set(false);
    consumer.wakeup();
  }

  public long forwarded() {
    return forwarded;
  }
}
