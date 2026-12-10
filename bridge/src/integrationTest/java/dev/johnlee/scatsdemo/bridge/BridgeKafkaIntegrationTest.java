package dev.johnlee.scatsdemo.bridge;

import static org.assertj.core.api.Assertions.assertThat;

import dev.johnlee.scatsdemo.bridge.app.BridgeLoop;
import dev.johnlee.scatsdemo.bridge.app.Forwarder;
import dev.johnlee.scatsdemo.bridge.app.KinesisPort;
import dev.johnlee.scatsdemo.bridge.domain.KinesisRecord;
import dev.johnlee.scatsdemo.events.EventType;
import dev.johnlee.scatsdemo.events.Heartbeat;
import dev.johnlee.scatsdemo.events.TrafficEvent;
import dev.johnlee.scatsdemo.events.TrafficEventSerde;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;

/**
 * At-least-once against a real broker: when Kinesis rejects a batch nothing is committed, so a new
 * consumer in the same group receives the same events again; after success the offsets are
 * committed and a restart receives nothing new.
 */
@Testcontainers
class BridgeKafkaIntegrationTest {

  @Container static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:3.9.1");

  static KafkaConsumer<String, TrafficEvent> consumer() {
    return new KafkaConsumer<>(
        Map.of(
            ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG,
            KAFKA.getBootstrapServers(),
            ConsumerConfig.GROUP_ID_CONFIG,
            "bridge-it",
            ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG,
            false,
            ConsumerConfig.AUTO_OFFSET_RESET_CONFIG,
            "earliest"),
        new StringDeserializer(),
        new TrafficEventSerde().deserializer());
  }

  @Test
  void resendsUntilKinesisAcceptsThenCommits() throws Exception {
    String topic = EventType.HEARTBEAT.topic();
    try (var admin = AdminClient.create(Map.of("bootstrap.servers", KAFKA.getBootstrapServers()))) {
      admin.createTopics(List.of(new NewTopic(topic, 1, (short) 1))).all().get();
    }
    try (var producer =
        new KafkaProducer<>(
            Map.<String, Object>of("bootstrap.servers", KAFKA.getBootstrapServers()),
            new StringSerializer(),
            new TrafficEventSerde().serializer())) {
      for (int i = 0; i < 5; i++) {
        producer
            .send(
                new ProducerRecord<>(
                    topic,
                    "S1",
                    new Heartbeat("e" + i, "S1", "R01", Instant.now(), Instant.now(), i)))
            .get();
      }
    }
    List<KinesisRecord> accepted = new ArrayList<>();
    AtomicBoolean kinesisDown = new AtomicBoolean(true);
    KinesisPort kinesis =
        records -> {
          if (kinesisDown.get()) {
            return java.util.stream.IntStream.range(0, records.size()).boxed().toList();
          }
          accepted.addAll(records);
          return List.of();
        };
    var forwarder = new Forwarder(kinesis, d -> {}, 2, Duration.ZERO);

    try (var c = consumer()) {
      var loop = new BridgeLoop(c, forwarder, List.of(topic), Duration.ofSeconds(5));
      c.subscribe(List.of(topic));
      assertThat(loop.pollOnce()).isZero(); // Kinesis down: nothing committed
    }
    kinesisDown.set(false);
    try (var c = consumer()) {
      var loop = new BridgeLoop(c, forwarder, List.of(topic), Duration.ofSeconds(5));
      c.subscribe(List.of(topic));
      int n = 0;
      for (int i = 0; i < 10 && n < 5; i++) {
        n += loop.pollOnce();
      }
      assertThat(n).isEqualTo(5); // same events re-delivered and accepted
    }
    try (var c = consumer()) {
      var loop = new BridgeLoop(c, forwarder, List.of(topic), Duration.ofSeconds(2));
      c.subscribe(List.of(topic));
      assertThat(loop.pollOnce()).isZero(); // committed: nothing new after restart
    }
    assertThat(accepted).hasSize(5);
  }
}
