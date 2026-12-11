package dev.johnlee.scatsdemo.siteapi.app;

import dev.johnlee.scatsdemo.siteapi.domain.Models.Actor;
import dev.johnlee.scatsdemo.siteapi.domain.Models.Alert;
import dev.johnlee.scatsdemo.siteapi.domain.Models.CountPoint;
import dev.johnlee.scatsdemo.siteapi.domain.TimeRange;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Port for hot telemetry written by the status processor: counts and alerts. */
public interface TelemetryRepository {

  boolean detectorExists(String detectorId);

  /** Counts in the window with a rolling 15-minute average volume (window function). */
  List<CountPoint> counts(String detectorId, TimeRange range, int intervalSeconds);

  List<Alert> alerts(boolean openOnly, String siteId, String regionId, int limit);

  Optional<Alert> alert(UUID alertId);

  /** Records the acknowledgement unless one exists; true when this call acknowledged it. */
  boolean acknowledge(UUID alertId, String comment, Actor actor, Instant at);

  /** Creates upcoming daily partitions and drops expired ones. */
  void maintainPartitions();
}
