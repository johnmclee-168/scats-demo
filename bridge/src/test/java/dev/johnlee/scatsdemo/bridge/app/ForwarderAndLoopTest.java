package dev.johnlee.scatsdemo.bridge.app;

import static org.assertj.core.api.Assertions.assertThat;

import dev.johnlee.scatsdemo.bridge.domain.KinesisRecord;
import dev.johnlee.scatsdemo.events.EventType;
import dev.johnlee.scatsdemo.events.Heartbeat;
import dev.johnlee.scatsdemo.events.TrafficEvent;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.MockConsumer;
import org.apache.kafka.clients.consumer.OffsetResetStrategy;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.Test;

/**
 * Forwarder: chunks of 500, retries only failed records with backoff, gives up after max attempts.
 * Loop: commits offsets only after success; on failure seeks back so the batch is re-sent.
 */
class ForwarderAndLoopTest {

  static final Instant T = Instant.parse("2026-12-10T09:00:00Z");

  static List<TrafficEvent> events(int n) {
    return IntStream.range(0, n)
        .mapToObj(i -> (TrafficEvent) new Heartbeat("e" + i, "S" + (i % 7), "R01", T, T, i))
        .toList();
  }

  /** Fails the given indexes on the first call(s), records every call. */
  static class FakeKinesis implements KinesisPort {
    final List<List<KinesisRecord>> calls = new ArrayList<>();
    List<List<Integer>> failures = new ArrayList<>();

    @Override
    public List<Integer> putRecords(List<KinesisRecord> records) {
      calls.add(records);
      return failures.isEmpty() ? List.of() : failures.removeFirst();
    }
  }

  final List<Duration> sleeps = new ArrayList<>();

  @Test
  void forward_splitsIntoBatchesOf500() throws Exception {
    var kinesis = new FakeKinesis();
    assertThat(new Forwarder(kinesis, sleeps::add, 3, Duration.ofMillis(100)).forward(events(1201)))
        .isTrue();
    assertThat(kinesis.calls).extracting(List::size).containsExactly(500, 500, 201);
    assertThat(sleeps).isEmpty();
  }

  @Test
  void forward_retriesOnlyFailedRecordsWithBackoff() throws Exception {
    var kinesis = new FakeKinesis();
    kinesis.failures = new ArrayList<>(List.of(List.of(1, 3), List.of(0)));
    assertThat(new Forwarder(kinesis, sleeps::add, 5, Duration.ofMillis(100)).forward(events(4)))
        .isTrue();
    assertThat(kinesis.calls).extracting(List::size).containsExactly(4, 2, 1);
    assertThat(kinesis.calls.get(2).getFirst()).isSameAs(kinesis.calls.get(1).getFirst());
    assertThat(sleeps).containsExactly(Duration.ofMillis(100), Duration.ofMillis(200));
  }

  @Test
  void forward_givesUpAfterMaxAttempts() throws Exception {
    var kinesis = new FakeKinesis();
    kinesis.failures = new ArrayList<>(List.of(List.of(0), List.of(0), List.of(0)));
    assertThat(new Forwarder(kinesis, sleeps::add, 3, Duration.ofMillis(10)).forward(events(2)))
        .isFalse();
    assertThat(kinesis.calls).hasSize(3);
  }

  MockConsumer<String, TrafficEvent> consumer(TopicPartition tp, int n) {
    var c = new MockConsumer<String, TrafficEvent>(OffsetResetStrategy.EARLIEST);
    c.subscribe(List.of(tp.topic()));
    c.rebalance(List.of(tp));
    Map<TopicPartition, Long> begin = new HashMap<>();
    begin.put(tp, 0L);
    c.updateBeginningOffsets(begin);
    var evts = events(n);
    for (int i = 0; i < n; i++) {
      c.addRecord(new ConsumerRecord<>(tp.topic(), 0, i, "k", evts.get(i)));
    }
    return c;
  }

  @Test
  void loop_commitsOnlyAfterSuccess() throws Exception {
    var tp = new TopicPartition(EventType.HEARTBEAT.topic(), 0);
    var c = consumer(tp, 3);
    var kinesis = new FakeKinesis();
    var loop =
        new BridgeLoop(
            c,
            new Forwarder(kinesis, sleeps::add, 2, Duration.ZERO),
            List.of(tp.topic()),
            Duration.ofMillis(10));
    assertThat(loop.pollOnce()).isEqualTo(3);
    assertThat(c.committed(java.util.Set.of(tp)).get(tp).offset()).isEqualTo(3);
    assertThat(loop.forwarded()).isEqualTo(3);
    assertThat(loop.pollOnce()).isZero();
  }

  @Test
  void loop_rewindsOnFailureSoTheBatchIsResent() throws Exception {
    var tp = new TopicPartition(EventType.HEARTBEAT.topic(), 0);
    var c = consumer(tp, 2);
    var kinesis = new FakeKinesis();
    kinesis.failures = new ArrayList<>(List.of(List.of(0), List.of(0)));
    var loop =
        new BridgeLoop(
            c,
            new Forwarder(kinesis, sleeps::add, 2, Duration.ZERO),
            List.of(tp.topic()),
            Duration.ofMillis(10));
    assertThat(loop.pollOnce()).isZero();
    assertThat(c.committed(java.util.Set.of(tp)).get(tp)).isNull();
    assertThat(c.position(tp)).isZero();
  }

  @Test
  void loop_runAndStop() {
    var tp = new TopicPartition(EventType.HEARTBEAT.topic(), 0);
    var c = consumer(tp, 0);
    var loop =
        new BridgeLoop(
            c,
            new Forwarder(new FakeKinesis(), sleeps::add, 1, Duration.ZERO),
            List.of(tp.topic()),
            Duration.ofMillis(10));
    loop.stop();
    loop.run();
    assertThat(c.closed()).isTrue();
  }
}
