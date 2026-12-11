package dev.johnlee.scatsdemo.simulator.app;

import static org.assertj.core.api.Assertions.assertThat;

import dev.johnlee.scatsdemo.events.CycleReport;
import dev.johnlee.scatsdemo.events.DetectorCount;
import dev.johnlee.scatsdemo.events.Heartbeat;
import dev.johnlee.scatsdemo.events.Ids.SeededDetector;
import dev.johnlee.scatsdemo.events.TrafficEvent;
import dev.johnlee.scatsdemo.simulator.MutableClock;
import dev.johnlee.scatsdemo.simulator.domain.Chaos;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Engine behaviour on a 2-region, 3-site network: heartbeats, minute events, link loss (heartbeats
 * dropped, events buffered then released late), duplicates, delays, detector faults, daily files.
 */
class SimulatorEngineTest {

  static final Instant T0 = Instant.parse("2026-12-10T00:00:30Z");
  final List<TrafficEvent> published = new ArrayList<>();
  final Map<String, List<String>> files = new HashMap<>();
  final MutableClock clock = new MutableClock(T0);
  final Chaos chaos = new Chaos();
  SimulatorEngine engine;

  static final List<SeededDetector> NETWORK =
      List.of(
          new SeededDetector("R01", "R01-S001", "R01-S001-A1-D1", true),
          new SeededDetector("R01", "R01-S001", "R01-S001-A1-D2", false),
          new SeededDetector("R01", "R01-S002", "R01-S002-A1-D1", true),
          new SeededDetector("R02", "R02-S001", "R02-S001-A1-D1", true));

  @BeforeEach
  void setUp() {
    engine =
        new SimulatorEngine(
            published::addAll,
            (region, date, lines) -> {
              files.put(region + "/" + date, lines);
              return region + "/" + date;
            },
            clock,
            chaos,
            7,
            NETWORK);
  }

  @Test
  void heartbeatTick_sendsOneHeartbeatPerSiteWithIncreasingSequence() {
    assertThat(engine.heartbeatTick()).isEqualTo(3);
    engine.heartbeatTick();
    assertThat(published).allMatch(e -> e instanceof Heartbeat);
    assertThat(
            published.stream()
                .filter(e -> e.siteId().equals("R01-S001"))
                .map(e -> ((Heartbeat) e).sequence()))
        .containsExactly(1L, 2L);
    assertThat(engine.regions()).containsExactlyInAnyOrder("R01", "R02");
  }

  @Test
  void minuteTick_emitsCountsAndCycleReportsWithStableIds() {
    Instant minute = Instant.parse("2026-12-10T00:00:00Z");
    assertThat(engine.minuteTick(minute)).isEqualTo(4 + 3);
    var first = List.copyOf(published);
    published.clear();
    engine.minuteTick(minute);
    assertThat(published)
        .extracting(TrafficEvent::eventId)
        .isEqualTo(first.stream().map(TrafficEvent::eventId).toList());
    var dc = (DetectorCount) first.getFirst();
    assertThat(dc.intervalStart()).isEqualTo(minute);
    assertThat(dc.eventTime()).isEqualTo(minute.plusSeconds(60));
    assertThat(first).filteredOn(e -> e instanceof CycleReport).hasSize(3);
  }

  @Test
  void linkLoss_dropsHeartbeatsBuffersEventsAndReleasesThemLate() {
    chaos.loseLink("R02", T0.plusSeconds(120));
    engine.heartbeatTick();
    assertThat(published).noneMatch(e -> e.regionId().equals("R02"));
    engine.minuteTick(Instant.parse("2026-12-10T00:00:00Z"));
    assertThat(published).noneMatch(e -> e.regionId().equals("R02"));
    assertThat(engine.bufferedCount("R02")).isEqualTo(2);
    published.clear();
    clock.advance(Duration.ofSeconds(120));
    engine.heartbeatTick();
    assertThat(published)
        .filteredOn(e -> e.regionId().equals("R02") && !(e instanceof Heartbeat))
        .hasSize(2);
    assertThat(engine.bufferedCount("R02")).isZero();
  }

  @Test
  void restoreLink_releasesBufferNow() {
    chaos.loseLink("R01", T0.plusSeconds(600));
    engine.minuteTick(Instant.parse("2026-12-10T00:00:00Z"));
    published.clear();
    assertThat(engine.restoreLink("R01")).isEqualTo(5);
    assertThat(published).hasSize(5);
    assertThat(engine.restoreLink("R01")).isZero();
  }

  @Test
  void duplicatesAndDelays() {
    chaos.setDuplicatePct(50);
    chaos.setDelayPct(50);
    engine.minuteTick(Instant.parse("2026-12-10T00:00:00Z"));
    long distinct = published.stream().map(TrafficEvent::eventId).distinct().count();
    assertThat(published.size()).isGreaterThanOrEqualTo((int) distinct);
    int delayed = engine.delayedCount();
    assertThat(distinct + delayed).isEqualTo(7);
    published.clear();
    clock.advance(SimulatorEngine.DELAY);
    engine.heartbeatTick();
    assertThat(published).filteredOn(e -> !(e instanceof Heartbeat)).hasSize(delayed);
  }

  @Test
  void detectorFaults_produceStuckAndDeadReadings() {
    chaos.stick("R01-S001-A1-D1", T0.plusSeconds(600));
    chaos.kill("R01-S002-A1-D1", T0.plusSeconds(600));
    engine.minuteTick(Instant.parse("2026-12-10T00:00:00Z"));
    var byDetector = new HashMap<String, DetectorCount>();
    published.stream()
        .filter(e -> e instanceof DetectorCount)
        .map(e -> (DetectorCount) e)
        .forEach(d -> byDetector.put(d.detectorId(), d));
    assertThat(byDetector.get("R01-S001-A1-D1").occupancyPct())
        .isEqualTo(SimulatorEngine.STUCK_OCCUPANCY);
    assertThat(byDetector.get("R01-S002-A1-D1").volume()).isZero();
    assertThat(engine.hasDetector("R01-S002-A1-D1")).isTrue();
    assertThat(engine.hasDetector("nope")).isFalse();
  }

  @Test
  void dailyFiles_containWhatWasProducedOnce() {
    chaos.setDuplicatePct(50);
    engine.minuteTick(Instant.parse("2026-12-10T00:00:00Z"));
    var written = engine.writeDailyFiles(LocalDate.parse("2026-12-10"));
    assertThat(written).containsExactly("R01/2026-12-10", "R02/2026-12-10");
    assertThat(files.get("R01/2026-12-10")).hasSize(1 + 3);
    clock.advance(Duration.ofDays(1));
    assertThat(engine.writeYesterday()).containsExactly("R01/2026-12-10", "R02/2026-12-10");
    assertThat(SimulatorEngine.uuid("a", "b")).isEqualTo(SimulatorEngine.uuid("a", "b"));
  }

  @Test
  void scheduler_delegatesToEngine() {
    var scheduler = new SimulatorScheduler(engine, clock);
    scheduler.heartbeats();
    scheduler.minute();
    scheduler.dailyFiles();
    assertThat(published).isNotEmpty();
  }
}
