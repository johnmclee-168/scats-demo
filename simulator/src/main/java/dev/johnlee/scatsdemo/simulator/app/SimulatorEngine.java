package dev.johnlee.scatsdemo.simulator.app;

import dev.johnlee.scatsdemo.events.CycleReport;
import dev.johnlee.scatsdemo.events.DetectorCount;
import dev.johnlee.scatsdemo.events.Heartbeat;
import dev.johnlee.scatsdemo.events.Ids;
import dev.johnlee.scatsdemo.events.Ids.SeededDetector;
import dev.johnlee.scatsdemo.events.TrafficEvent;
import dev.johnlee.scatsdemo.simulator.domain.Chaos;
import dev.johnlee.scatsdemo.simulator.domain.DailyTotals;
import dev.johnlee.scatsdemo.simulator.domain.TrafficModel;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

/**
 * Generates the synthetic field traffic for the seeded network: heartbeats every tick, detector
 * counts and cycle reports every minute, and the daily file per region. Chaos switches drop
 * heartbeats and buffer events during a region link loss (they arrive late when it returns), and
 * duplicate or delay a percentage of events. Event ids are name-based UUIDs, so re-running a minute
 * produces the same ids and consumers deduplicate them.
 */
public class SimulatorEngine {

  static final Duration DELAY = Duration.ofMinutes(5);
  static final double STUCK_OCCUPANCY = 37.0;
  static final int STUCK_VOLUME = 12;

  private final EventPublisher publisher;
  private final DailyFileSink files;
  private final Clock clock;
  private final TrafficModel model;
  private final Chaos chaos;
  private final DailyTotals totals = new DailyTotals();
  private final SplittableRandom random;
  private final Map<String, List<SeededDetector>> detectorsBySite;
  private final Map<String, String> regionOfSite;
  private final Map<String, AtomicLong> sequences = new ConcurrentHashMap<>();
  private final Map<String, List<TrafficEvent>> buffered = new ConcurrentHashMap<>();
  private final ConcurrentLinkedQueue<Delayed> delayed = new ConcurrentLinkedQueue<>();

  record Delayed(TrafficEvent event, Instant releaseAt) {}

  public SimulatorEngine(
      EventPublisher publisher, DailyFileSink files, Clock clock, Chaos chaos, long seed) {
    this(publisher, files, clock, chaos, seed, Ids.seededDetectors());
  }

  SimulatorEngine(
      EventPublisher publisher,
      DailyFileSink files,
      Clock clock,
      Chaos chaos,
      long seed,
      List<SeededDetector> network) {
    this.publisher = publisher;
    this.files = files;
    this.clock = clock;
    this.chaos = chaos;
    this.model = new TrafficModel(seed);
    this.random = new SplittableRandom(seed);
    this.detectorsBySite =
        network.stream()
            .collect(
                Collectors.groupingBy(
                    SeededDetector::siteId, LinkedHashMap::new, Collectors.toList()));
    this.regionOfSite =
        network.stream()
            .collect(
                Collectors.toMap(SeededDetector::siteId, SeededDetector::regionId, (a, b) -> a));
  }

  public Set<String> regions() {
    return Set.copyOf(regionOfSite.values());
  }

  public boolean hasDetector(String detectorId) {
    return detectorsBySite.values().stream()
        .flatMap(Collection::stream)
        .anyMatch(d -> d.detectorId().equals(detectorId));
  }

  /** Every few seconds: release ended link losses and due delayed events, then send heartbeats. */
  public synchronized int heartbeatTick() {
    Instant now = clock.instant();
    List<TrafficEvent> out = new ArrayList<>();
    for (String region : chaos.expiredLinkLosses(now)) {
      out.addAll(releaseBuffer(region));
    }
    for (Delayed d; (d = delayed.peek()) != null && !d.releaseAt().isAfter(now); ) {
      out.add(delayed.poll().event());
    }
    for (String siteId : detectorsBySite.keySet()) {
      String region = regionOfSite.get(siteId);
      if (chaos.isLinkLost(region, now)) {
        continue; // heartbeats are lost, not buffered: that is what the region monitor detects
      }
      long seq = sequences.computeIfAbsent(siteId, s -> new AtomicLong()).incrementAndGet();
      out.add(
          new Heartbeat(
              uuid("hb", siteId, Long.toString(seq), now.toString()),
              siteId,
              region,
              now,
              now,
              seq));
    }
    publisher.publish(out);
    return out.size();
  }

  /** Once a minute: counts for every detector and a cycle report per site for {@code minute}. */
  public synchronized int minuteTick(Instant minute) {
    Instant start = minute.truncatedTo(ChronoUnit.MINUTES);
    Instant now = clock.instant();
    List<TrafficEvent> out = new ArrayList<>();
    for (var entry : detectorsBySite.entrySet()) {
      String siteId = entry.getKey();
      String region = regionOfSite.get(siteId);
      List<TrafficEvent> siteEvents = new ArrayList<>();
      for (SeededDetector d : entry.getValue()) {
        TrafficModel.Reading r = reading(d, start, now);
        totals.add(region, siteId, d.detectorId(), start, r.volume(), r.occupancyPct());
        siteEvents.add(
            new DetectorCount(
                uuid("dc", d.detectorId(), start.toString()),
                siteId,
                region,
                start.plusSeconds(60),
                now,
                d.detectorId(),
                start,
                60,
                r.volume(),
                r.occupancyPct(),
                null));
      }
      siteEvents.add(
          new CycleReport(
              uuid("cr", siteId, start.toString()),
              siteId,
              region,
              start.plusSeconds(60),
              now,
              model.cycleSeconds(start),
              model.greenRatio(siteId, start)));
      if (chaos.isLinkLost(region, now)) {
        buffered.computeIfAbsent(region, k -> new ArrayList<>()).addAll(siteEvents);
        continue;
      }
      for (TrafficEvent e : siteEvents) {
        if (random.nextDouble() * 100 < chaos.delayPct()) {
          delayed.add(new Delayed(e, now.plus(DELAY)));
          continue;
        }
        out.add(e);
        if (random.nextDouble() * 100 < chaos.duplicatePct()) {
          out.add(e);
        }
      }
    }
    publisher.publish(out);
    return out.size();
  }

  private TrafficModel.Reading reading(SeededDetector d, Instant minute, Instant now) {
    if (chaos.isDead(d.detectorId(), now)) {
      return new TrafficModel.Reading(0, 0.0);
    }
    if (chaos.isStuck(d.detectorId(), now)) {
      return new TrafficModel.Reading(STUCK_VOLUME, STUCK_OCCUPANCY);
    }
    return model.reading(d.detectorId(), minute, d.strategic());
  }

  /** Restores a region's link now and publishes its buffered events (they arrive late). */
  public synchronized int restoreLink(String regionId) {
    chaos.restoreLink(regionId);
    List<TrafficEvent> events = releaseBuffer(regionId);
    publisher.publish(events);
    return events.size();
  }

  private List<TrafficEvent> releaseBuffer(String region) {
    List<TrafficEvent> events = buffered.remove(region);
    return events == null ? List.of() : events;
  }

  /** Writes every region's daily file for {@code date} and returns their locations. */
  public List<String> writeDailyFiles(LocalDate date) {
    List<String> locations = new ArrayList<>();
    for (String region : totals.regions(date).stream().sorted().toList()) {
      locations.add(files.write(region, date, totals.csv(region, date)));
    }
    totals.forgetBefore(date.minusDays(1));
    return locations;
  }

  /** Writes yesterday's files (UTC); called shortly after midnight. */
  public List<String> writeYesterday() {
    return writeDailyFiles(LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC).minusDays(1));
  }

  int bufferedCount(String region) {
    List<TrafficEvent> b = buffered.get(region);
    return b == null ? 0 : b.size();
  }

  int delayedCount() {
    return delayed.size();
  }

  static String uuid(String... parts) {
    return UUID.nameUUIDFromBytes(String.join("|", parts).getBytes(StandardCharsets.UTF_8))
        .toString();
  }
}
