package dev.johnlee.scatsdemo.statusprocessor.app;

import dev.johnlee.scatsdemo.events.ControllerEvent;
import dev.johnlee.scatsdemo.events.CycleReport;
import dev.johnlee.scatsdemo.events.DetectorCount;
import dev.johnlee.scatsdemo.events.Heartbeat;
import dev.johnlee.scatsdemo.events.TrafficEvent;
import dev.johnlee.scatsdemo.statusprocessor.domain.DegreeOfSaturation;
import dev.johnlee.scatsdemo.statusprocessor.domain.DetectorHealth;
import dev.johnlee.scatsdemo.statusprocessor.domain.Intervals;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.apache.kafka.streams.KeyValue;
import org.apache.kafka.streams.processor.PunctuationType;
import org.apache.kafka.streams.processor.api.Processor;
import org.apache.kafka.streams.processor.api.ProcessorContext;
import org.apache.kafka.streams.processor.api.Record;
import org.apache.kafka.streams.state.KeyValueIterator;
import org.apache.kafka.streams.state.KeyValueStore;

/**
 * Per-partition processing of field events (Processor API):
 *
 * <ul>
 *   <li>heartbeats update a per-site "last seen" store (wall clock); a punctuator marks sites whose
 *       heartbeats stopped for longer than the threshold as link-lost (FLEXILINK + alert), and the
 *       next heartbeat restores them;
 *   <li>detector counts get a DS estimate (from the site's last green ratio) and a health score; a
 *       health transition opens or closes a detector alert, only for non-duplicate events;
 *   <li>cycle reports update the green ratio; controller events go to the store as-is.
 * </ul>
 */
public class TrafficProcessor implements Processor<String, TrafficEvent, Void, Void> {

  public static final String HEARTBEATS = "site-last-heartbeat";
  public static final String SITE_REGION = "site-region";
  public static final String LINK_LOST = "site-link-lost";
  public static final String GREEN = "site-green-ratio";
  public static final String HEALTH = "detector-health";
  public static final List<String> STORES =
      List.of(HEARTBEATS, SITE_REGION, LINK_LOST, GREEN, HEALTH);

  /** Oldest heartbeat age (ms) among sites whose link is up; exported as a gauge. */
  public static final AtomicLong MAX_HEARTBEAT_AGE_MS = new AtomicLong();

  private final StatusSink sink;
  private final Duration threshold;
  private final Duration checkInterval;
  private ProcessorContext<Void, Void> context;
  private KeyValueStore<String, Long> heartbeats;
  private KeyValueStore<String, String> siteRegion;
  private KeyValueStore<String, Long> linkLost;
  private KeyValueStore<String, Double> green;
  private KeyValueStore<String, String> health;

  public TrafficProcessor(StatusSink sink, Duration threshold, Duration checkInterval) {
    this.sink = sink;
    this.threshold = threshold;
    this.checkInterval = checkInterval;
  }

  @Override
  public void init(ProcessorContext<Void, Void> ctx) {
    this.context = ctx;
    heartbeats = ctx.getStateStore(HEARTBEATS);
    siteRegion = ctx.getStateStore(SITE_REGION);
    linkLost = ctx.getStateStore(LINK_LOST);
    green = ctx.getStateStore(GREEN);
    health = ctx.getStateStore(HEALTH);
    ctx.schedule(checkInterval, PunctuationType.WALL_CLOCK_TIME, this::checkLinks);
  }

  @Override
  public void process(Record<String, TrafficEvent> record) {
    TrafficEvent event = record.value();
    if (event == null) {
      return;
    }
    switch (event) {
      case Heartbeat h -> onHeartbeat(h);
      case DetectorCount c -> onCount(c);
      case CycleReport c -> {
        green.put(c.siteId(), c.greenRatio());
        sink.recordCycle(c);
      }
      case ControllerEvent c -> sink.recordControllerEvent(c);
    }
  }

  private void onHeartbeat(Heartbeat h) {
    long now = context.currentSystemTimeMs();
    if (!sink.recordHeartbeat(h)) {
      forget(h.siteId());
      return;
    }
    heartbeats.put(h.siteId(), now);
    siteRegion.put(h.siteId(), h.regionId());
    if (linkLost.get(h.siteId()) != null) {
      sink.linkRestored(h.siteId(), h.regionId(), Instant.ofEpochMilli(now));
      linkLost.delete(h.siteId());
    }
  }

  private void onCount(DetectorCount c) {
    DetectorHealth.Step step =
        DetectorHealth.parse(health.get(c.detectorId())).next(c.volume(), c.occupancyPct());
    var ds = DegreeOfSaturation.estimate(c.occupancyPct(), green.get(c.siteId()));
    if (!sink.recordCount(c, ds, step.state().flag())) {
      return; // duplicate or unknown detector: do not advance the health state twice
    }
    health.put(c.detectorId(), step.state().serialise());
    switch (step.transition()) {
      case BECAME_STUCK, BECAME_DEAD ->
          sink.detectorFault(c.siteId(), c.detectorId(), step.state().flag(), c.eventTime());
      case RECOVERED -> sink.detectorRecovered(c.siteId(), c.detectorId(), c.eventTime());
      case NONE -> {
        // nothing changed
      }
    }
  }

  /** Punctuator: sites silent for longer than the threshold become link-lost (once). */
  void checkLinks(long nowMs) {
    List<KeyValue<String, Long>> lost = new ArrayList<>();
    long maxAge = 0;
    try (KeyValueIterator<String, Long> it = heartbeats.all()) {
      while (it.hasNext()) {
        KeyValue<String, Long> kv = it.next();
        boolean alreadyLost = linkLost.get(kv.key) != null;
        if (!alreadyLost) {
          maxAge = Math.max(maxAge, nowMs - kv.value);
        }
        if (!alreadyLost && Intervals.linkLost(kv.value, nowMs, threshold.toMillis())) {
          lost.add(kv);
        }
      }
    }
    MAX_HEARTBEAT_AGE_MS.set(maxAge);
    for (KeyValue<String, Long> kv : lost) {
      String region = siteRegion.get(kv.key);
      if (sink.linkLost(kv.key, region, Instant.ofEpochMilli(nowMs))) {
        linkLost.put(kv.key, nowMs);
      } else {
        forget(kv.key);
      }
    }
  }

  private void forget(String siteId) {
    heartbeats.delete(siteId);
    siteRegion.delete(siteId);
    linkLost.delete(siteId);
    green.delete(siteId);
  }
}
