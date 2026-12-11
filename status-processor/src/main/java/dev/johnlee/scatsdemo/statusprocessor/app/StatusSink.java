package dev.johnlee.scatsdemo.statusprocessor.app;

import dev.johnlee.scatsdemo.events.ControllerEvent;
import dev.johnlee.scatsdemo.events.CycleReport;
import dev.johnlee.scatsdemo.events.DetectorCount;
import dev.johnlee.scatsdemo.events.Heartbeat;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * Port to the operational store. Every write is idempotent (ADR-008): events are deduplicated on
 * eventId, status changes are guarded by event time, alerts are unique while open.
 */
public interface StatusSink {

  /**
   * Stores a 1-minute count and merges it into its 15-minute bucket.
   *
   * @return false if the event was a duplicate or the detector is unknown (nothing changed)
   */
  boolean recordCount(DetectorCount count, BigDecimal ds, String qualityFlag);

  /** Records liveness; returns false if the site no longer exists. */
  boolean recordHeartbeat(Heartbeat heartbeat);

  void recordCycle(CycleReport report);

  /** Applies a controller event once; mode changes only if newer than the last applied event. */
  boolean recordControllerEvent(ControllerEvent event);

  /** Site to FLEXILINK, LINK_LOST alert opened; returns false if the site no longer exists. */
  boolean linkLost(String siteId, String regionId, Instant at);

  /** Site back to MASTERLINK, LINK_LOST alert closed with its duration. */
  void linkRestored(String siteId, String regionId, Instant at);

  void detectorFault(String siteId, String detectorId, String flag, Instant at);

  void detectorRecovered(String siteId, String detectorId, Instant at);
}
