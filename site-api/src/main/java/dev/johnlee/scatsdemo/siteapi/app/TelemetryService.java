package dev.johnlee.scatsdemo.siteapi.app;

import dev.johnlee.scatsdemo.siteapi.domain.InvalidRequestException;
import dev.johnlee.scatsdemo.siteapi.domain.Models.Alert;
import dev.johnlee.scatsdemo.siteapi.domain.Models.CountPoint;
import dev.johnlee.scatsdemo.siteapi.domain.NotFoundException;
import dev.johnlee.scatsdemo.siteapi.domain.TimeRange;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read use cases over hot telemetry: detector counts (last 48 h) and alerts. */
@Service
public class TelemetryService {

  private final TelemetryRepository telemetry;
  private final Clock clock;

  public TelemetryService(TelemetryRepository telemetry, Clock clock) {
    this.telemetry = telemetry;
    this.clock = clock;
  }

  /** Defaults to the last 2 hours when {@code from}/{@code to} are omitted. */
  @Transactional(readOnly = true)
  public List<CountPoint> counts(String detectorId, Instant from, Instant to, Integer interval) {
    Instant end = to == null ? clock.instant() : to;
    Instant start = from == null ? end.minus(Duration.ofHours(2)) : from;
    TimeRange range = new TimeRange(start, end);
    int seconds = TimeRange.interval(interval);
    if (!telemetry.detectorExists(detectorId)) {
      throw new NotFoundException("detector", detectorId);
    }
    return telemetry.counts(detectorId, range, seconds);
  }

  @Transactional(readOnly = true)
  public List<Alert> alerts(String state, String siteId, String regionId, Integer limit) {
    boolean openOnly;
    if (state == null || state.equalsIgnoreCase("open")) {
      openOnly = true;
    } else if (state.equalsIgnoreCase("all")) {
      openOnly = false;
    } else {
      throw new InvalidRequestException("state", "must be open or all");
    }
    int max = limit == null ? 200 : limit;
    if (max < 1 || max > 1000) {
      throw new InvalidRequestException("limit", "must be between 1 and 1000");
    }
    return telemetry.alerts(openOnly, blankToNull(siteId), blankToNull(regionId), max);
  }

  private static String blankToNull(String s) {
    return s == null || s.isBlank() ? null : s;
  }
}
