package dev.johnlee.scatsdemo.statusprocessor.app;

import static org.assertj.core.api.Assertions.assertThat;

import dev.johnlee.scatsdemo.events.ControllerEvent;
import dev.johnlee.scatsdemo.events.CycleReport;
import dev.johnlee.scatsdemo.events.DetectorCount;
import dev.johnlee.scatsdemo.events.EventType;
import dev.johnlee.scatsdemo.events.Heartbeat;
import dev.johnlee.scatsdemo.events.TrafficEvent;
import dev.johnlee.scatsdemo.events.TrafficEventSerde;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import org.apache.kafka.common.serialization.StringSerializer;
import org.apache.kafka.streams.StreamsConfig;
import org.apache.kafka.streams.TestInputTopic;
import org.apache.kafka.streams.TopologyTestDriver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The status topology with TopologyTestDriver (no broker) and a recording sink: link loss after the
 * threshold and recovery on the next heartbeat, DS from the last green ratio, detector faults
 * raised once and only for non-duplicate events, controller events, deleted sites forgotten.
 */
class TrafficProcessorTest {

  static final Instant T = Instant.parse("2026-12-10T09:00:00Z");

  /** Records sink calls; "applies" every event id once, like the JDBC sink. */
  static class RecordingSink implements StatusSink {
    final List<String> calls = new ArrayList<>();
    final Set<String> seen = new HashSet<>();
    final Set<String> deletedSites = new HashSet<>();
    final List<BigDecimal> ds = new ArrayList<>();

    @Override
    public boolean recordCount(DetectorCount c, BigDecimal d, String flag) {
      if (!seen.add(c.eventId())) {
        return false;
      }
      ds.add(d);
      calls.add("count " + c.detectorId() + " " + flag);
      return true;
    }

    @Override
    public boolean recordHeartbeat(Heartbeat h) {
      return !deletedSites.contains(h.siteId());
    }

    @Override
    public void recordCycle(CycleReport r) {
      calls.add("cycle " + r.siteId());
    }

    @Override
    public boolean recordControllerEvent(ControllerEvent e) {
      calls.add("controller " + e.kind());
      return true;
    }

    @Override
    public boolean linkLost(String siteId, String regionId, Instant at) {
      if (deletedSites.contains(siteId)) {
        return false;
      }
      calls.add("lost " + siteId + " " + regionId);
      return true;
    }

    @Override
    public void linkRestored(String siteId, String regionId, Instant at) {
      calls.add("restored " + siteId);
    }

    @Override
    public void detectorFault(String siteId, String detectorId, String flag, Instant at) {
      calls.add("fault " + detectorId + " " + flag);
    }

    @Override
    public void detectorRecovered(String siteId, String detectorId, Instant at) {
      calls.add("recovered " + detectorId);
    }
  }

  RecordingSink sink;
  TopologyTestDriver driver;

  @BeforeEach
  void setUp() {
    sink = new RecordingSink();
    Properties p = new Properties();
    p.put(StreamsConfig.APPLICATION_ID_CONFIG, "test");
    p.put(StreamsConfig.BOOTSTRAP_SERVERS_CONFIG, "dummy:9092");
    driver =
        new TopologyTestDriver(
            TopologyFactory.build(sink, Duration.ofSeconds(30), Duration.ofSeconds(5)), p, T);
  }

  @AfterEach
  void tearDown() {
    driver.close();
  }

  TestInputTopic<String, TrafficEvent> topic(EventType type) {
    return driver.createInputTopic(
        type.topic(), new StringSerializer(), new TrafficEventSerde().serializer());
  }

  void heartbeat(String site, long seq) {
    topic(EventType.HEARTBEAT)
        .pipeInput(site, new Heartbeat(UUID.randomUUID().toString(), site, "R02", T, T, seq));
  }

  DetectorCount count(String id, int volume, double occ) {
    return new DetectorCount(
        id, "R02-S001", "R02", T, T, "R02-S001-A1-D1", T, 60, volume, occ, null);
  }

  @Test
  void linkLostAfterThresholdOnceThenRestoredByNextHeartbeat() {
    heartbeat("R02-S001", 1);
    driver.advanceWallClockTime(Duration.ofSeconds(25));
    assertThat(sink.calls).isEmpty();
    assertThat(TrafficProcessor.MAX_HEARTBEAT_AGE_MS.get()).isBetween(20_000L, 25_000L);
    driver.advanceWallClockTime(Duration.ofSeconds(10));
    assertThat(sink.calls).containsExactly("lost R02-S001 R02");
    driver.advanceWallClockTime(Duration.ofSeconds(30));
    assertThat(sink.calls).containsExactly("lost R02-S001 R02");
    heartbeat("R02-S001", 2);
    assertThat(sink.calls).containsExactly("lost R02-S001 R02", "restored R02-S001");
  }

  @Test
  void deletedSitesAreForgotten() {
    heartbeat("R09-S001", 1);
    sink.deletedSites.add("R09-S001");
    driver.advanceWallClockTime(Duration.ofSeconds(40));
    driver.advanceWallClockTime(Duration.ofSeconds(40));
    assertThat(sink.calls).isEmpty();
    heartbeat("R09-S001", 2);
    driver.advanceWallClockTime(Duration.ofSeconds(40));
    assertThat(sink.calls).isEmpty();
  }

  @Test
  void dsUsesTheLastGreenRatio() {
    topic(EventType.DETECTOR_COUNT).pipeInput("R02-S001", count("e1", 10, 30.0));
    topic(EventType.CYCLE_REPORT)
        .pipeInput("R02-S001", new CycleReport("c1", "R02-S001", "R02", T, T, 90, 0.25));
    topic(EventType.DETECTOR_COUNT).pipeInput("R02-S001", count("e2", 10, 20.0));
    assertThat(sink.ds).containsExactly(new BigDecimal("0.600"), new BigDecimal("0.800"));
    assertThat(sink.calls).contains("cycle R02-S001");
  }

  @Test
  void stuckDetectorRaisesOneFaultAndDuplicatesDoNotAdvanceHealth() {
    var counts = topic(EventType.DETECTOR_COUNT);
    for (int i = 0; i < 9; i++) {
      counts.pipeInput("R02-S001", count("s" + i, 12, 37.0));
      counts.pipeInput("R02-S001", count("s" + i, 12, 37.0)); // duplicate: ignored
    }
    assertThat(sink.calls).noneMatch(c -> c.startsWith("fault"));
    counts.pipeInput("R02-S001", count("s9", 12, 37.0));
    counts.pipeInput("R02-S001", count("s10", 12, 37.0));
    assertThat(sink.calls)
        .filteredOn(c -> c.startsWith("fault"))
        .containsExactly("fault R02-S001-A1-D1 STUCK");
    assertThat(sink.calls).contains("count R02-S001-A1-D1 STUCK");
    counts.pipeInput("R02-S001", count("s11", 9, 12.0));
    assertThat(sink.calls).last().isEqualTo("recovered R02-S001-A1-D1");
  }

  @Test
  void controllerEventsAreForwarded() {
    topic(EventType.CONTROLLER_EVENT)
        .pipeInput(
            "R02-S001",
            new ControllerEvent(
                "x", "R02-S001", "R02", T, T, "MODE_CHANGE", "MASTERLINK", "ISOLATED", null));
    assertThat(sink.calls).containsExactly("controller MODE_CHANGE");
  }
}
