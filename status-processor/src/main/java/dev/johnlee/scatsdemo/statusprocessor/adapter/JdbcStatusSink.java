package dev.johnlee.scatsdemo.statusprocessor.adapter;

import dev.johnlee.scatsdemo.events.ControllerEvent;
import dev.johnlee.scatsdemo.events.CycleReport;
import dev.johnlee.scatsdemo.events.DetectorCount;
import dev.johnlee.scatsdemo.events.Heartbeat;
import dev.johnlee.scatsdemo.statusprocessor.app.StatusSink;
import dev.johnlee.scatsdemo.statusprocessor.domain.Intervals;
import dev.johnlee.scatsdemo.statusprocessor.domain.ModeAlertPolicy;
import io.micrometer.core.instrument.MeterRegistry;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Idempotent writes to PostgreSQL (ADR-008). Each event's changes run in one transaction that
 * starts by inserting its eventId into processed_event; a conflict means "already applied". Status
 * changes are guarded by event time; open alerts are unique per site, type and detail.
 */
@Component
public class JdbcStatusSink implements StatusSink {

  static final Set<String> MODES = Set.of("MASTERLINK", "FLEXILINK", "ISOLATED", "FLASH");

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final MeterRegistry metrics;

  public JdbcStatusSink(JdbcClient jdbc, TransactionTemplate tx, MeterRegistry metrics) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.metrics = metrics;
    // Register every counter at zero, so Prometheus sees the first increase: a series that first
    // appears with value 9 shows no rate.
    for (String type : List.of("DetectorCount", "Heartbeat", "CycleReport")) {
      metrics.counter("scats.status.events", "type", type);
    }
    for (String name :
        List.of(
            "scats.status.duplicates",
            "scats.status.late.ignored",
            "scats.status.mode.changes",
            "scats.status.link.lost",
            "scats.status.link.restored")) {
      metrics.counter(name);
    }
    for (String severity : List.of("CRITICAL", "WARN")) {
      metrics.counter("scats.status.mode.alerts", "severity", severity);
    }
  }

  static OffsetDateTime ts(Instant i) {
    return OffsetDateTime.ofInstant(i, ZoneOffset.UTC);
  }

  private boolean firstTime(String eventId) {
    boolean first =
        jdbc.sql("INSERT INTO processed_event (event_id) VALUES (:id) ON CONFLICT DO NOTHING")
                .param("id", UUID.fromString(eventId))
                .update()
            == 1;
    if (!first) {
      metrics.counter("scats.status.duplicates").increment();
    }
    return first;
  }

  @Override
  public boolean recordCount(DetectorCount c, BigDecimal ds, String flag) {
    Boolean applied =
        tx.execute(
            s -> {
              if (!firstTime(c.eventId())) {
                return false;
              }
              int minute =
                  jdbc.sql(
                          """
                          INSERT INTO detector_count (detector_id, interval_start, interval_seconds, volume,
                                                      occupancy_pct, ds, quality_flag, samples)
                          SELECT d.detector_id, :start, 60, :v, :occ, CASE WHEN d.is_strategic THEN :ds END, :flag, 1
                          FROM detector d WHERE d.detector_id = :d
                          ON CONFLICT (detector_id, interval_seconds, interval_start) DO UPDATE
                            SET volume = EXCLUDED.volume, occupancy_pct = EXCLUDED.occupancy_pct,
                                ds = EXCLUDED.ds, quality_flag = EXCLUDED.quality_flag
                          """)
                      .param("start", ts(c.intervalStart()))
                      .param("v", c.volume())
                      .param("occ", BigDecimal.valueOf(c.occupancyPct()))
                      .param("ds", ds)
                      .param("flag", flag)
                      .param("d", c.detectorId())
                      .update();
              if (minute == 0) {
                return false; // unknown detector
              }
              jdbc.sql(
                      """
                      INSERT INTO detector_count (detector_id, interval_start, interval_seconds, volume,
                                                  occupancy_pct, ds, quality_flag, samples)
                      SELECT d.detector_id, :bucket, 900, :v, :occ, CASE WHEN d.is_strategic THEN :ds END, :flag, 1
                      FROM detector d WHERE d.detector_id = :d
                      ON CONFLICT (detector_id, interval_seconds, interval_start) DO UPDATE SET
                        volume = detector_count.volume + EXCLUDED.volume,
                        occupancy_pct = round((detector_count.occupancy_pct * detector_count.samples
                                               + EXCLUDED.occupancy_pct) / (detector_count.samples + 1), 2),
                        ds = CASE WHEN EXCLUDED.ds IS NULL THEN detector_count.ds
                                  ELSE round((coalesce(detector_count.ds, EXCLUDED.ds) * detector_count.samples
                                              + EXCLUDED.ds) / (detector_count.samples + 1), 3) END,
                        quality_flag = CASE WHEN EXCLUDED.quality_flag <> 'OK' THEN EXCLUDED.quality_flag
                                            ELSE detector_count.quality_flag END,
                        samples = detector_count.samples + 1
                      """)
                  .param("bucket", ts(Intervals.fifteenMinuteStart(c.intervalStart())))
                  .param("v", c.volume())
                  .param("occ", BigDecimal.valueOf(c.occupancyPct()))
                  .param("ds", ds)
                  .param("flag", flag)
                  .param("d", c.detectorId())
                  .update();
              return true;
            });
    metrics.counter("scats.status.events", "type", "DetectorCount").increment();
    return Boolean.TRUE.equals(applied);
  }

  @Override
  public boolean recordHeartbeat(Heartbeat h) {
    int rows =
        jdbc.sql(
                """
                UPDATE site_status SET last_heartbeat_at = greatest(coalesce(last_heartbeat_at, :t), :t)
                WHERE site_id = :s
                """)
            .param("t", ts(h.eventTime()))
            .param("s", h.siteId())
            .update();
    jdbc.sql(
            """
            UPDATE region SET last_heartbeat_at = greatest(coalesce(last_heartbeat_at, :t), :t)
            WHERE region_id = :r
            """)
        .param("t", ts(h.eventTime()))
        .param("r", h.regionId())
        .update();
    metrics.counter("scats.status.events", "type", "Heartbeat").increment();
    return rows == 1;
  }

  @Override
  public void recordCycle(CycleReport c) {
    jdbc.sql("UPDATE site_status SET green_ratio = :g WHERE site_id = :s")
        .param("g", BigDecimal.valueOf(c.greenRatio()))
        .param("s", c.siteId())
        .update();
    metrics.counter("scats.status.events", "type", "CycleReport").increment();
  }

  @Override
  public boolean recordControllerEvent(ControllerEvent e) {
    Boolean applied =
        tx.execute(
            s -> {
              if (!firstTime(e.eventId())) {
                return false;
              }
              if (!"MODE_CHANGE".equals(e.kind())
                  || e.modeAfter() == null
                  || !MODES.contains(e.modeAfter())) {
                return true;
              }
              int changed =
                  jdbc.sql(
                          """
                          UPDATE site_status SET mode = :m, mode_since = :t, last_event_time = :t,
                                 version = version + 1
                          WHERE site_id = :s AND last_event_time < :t
                          """)
                      .param("m", e.modeAfter())
                      .param("t", ts(e.eventTime()))
                      .param("s", e.siteId())
                      .update();
              if (changed == 1) {
                syncModeAlert(e.siteId(), e.modeAfter(), ts(e.eventTime()));
                metrics.counter("scats.status.mode.changes").increment();
              } else {
                metrics.counter("scats.status.late.ignored").increment();
              }
              return changed == 1;
            });
    return Boolean.TRUE.equals(applied);
  }

  /**
   * Keeps at most one open {@code MODE_CHANGE} alert per site, describing its current mode: the
   * previous one closes when the mode changes, and a degraded mode ({@link ModeAlertPolicy}) opens
   * a new one with the mode as its detail. Runs in the caller's transaction, after the guarded
   * update.
   */
  private void syncModeAlert(String siteId, String mode, OffsetDateTime at) {
    jdbc.sql(
            """
            UPDATE alert SET closed_at = :t
            WHERE site_id = :s AND type = 'MODE_CHANGE' AND closed_at IS NULL
            """)
        .param("t", at)
        .param("s", siteId)
        .update();
    ModeAlertPolicy.severityFor(mode)
        .ifPresent(
            severity -> {
              jdbc.sql(
                      """
                      INSERT INTO alert (alert_id, site_id, type, severity, detail, opened_at)
                      VALUES (:id, :s, 'MODE_CHANGE', :sev, :mode, :t) ON CONFLICT DO NOTHING
                      """)
                  .param("id", UUID.randomUUID())
                  .param("s", siteId)
                  .param("sev", severity)
                  .param("mode", mode)
                  .param("t", at)
                  .update();
              metrics.counter("scats.status.mode.alerts", "severity", severity).increment();
            });
  }

  @Override
  public boolean linkLost(String siteId, String regionId, Instant at) {
    Boolean exists =
        tx.execute(
            s -> {
              boolean site =
                  jdbc.sql("SELECT EXISTS (SELECT 1 FROM site WHERE site_id = :s)")
                      .param("s", siteId)
                      .query(Boolean.class)
                      .single();
              if (!site) {
                return false;
              }
              jdbc.sql(
                      """
                      UPDATE site_status SET mode = 'FLEXILINK', mode_since = :t, version = version + 1
                      WHERE site_id = :s AND mode = 'MASTERLINK'
                      """)
                  .param("t", ts(at))
                  .param("s", siteId)
                  .update();
              jdbc.sql(
                      """
                      INSERT INTO alert (alert_id, site_id, type, severity, opened_at)
                      VALUES (:id, :s, 'LINK_LOST', 'CRITICAL', :t) ON CONFLICT DO NOTHING
                      """)
                  .param("id", UUID.randomUUID())
                  .param("s", siteId)
                  .param("t", ts(at))
                  .update();
              jdbc.sql(
                      """
                      UPDATE region SET link_state = 'LINK_LOST' WHERE region_id = :r AND NOT EXISTS (
                        SELECT 1 FROM site s JOIN site_status st USING (site_id)
                        WHERE s.region_id = :r AND st.mode = 'MASTERLINK')
                      """)
                  .param("r", regionId)
                  .update();
              return true;
            });
    metrics.counter("scats.status.link.lost").increment();
    return Boolean.TRUE.equals(exists);
  }

  @Override
  public void linkRestored(String siteId, String regionId, Instant at) {
    tx.executeWithoutResult(
        s -> {
          jdbc.sql(
                  """
                  UPDATE site_status SET mode = 'MASTERLINK', mode_since = :t, version = version + 1
                  WHERE site_id = :s AND mode = 'FLEXILINK'
                  """)
              .param("t", ts(at))
              .param("s", siteId)
              .update();
          jdbc.sql(
                  """
                  UPDATE alert SET closed_at = :t
                  WHERE site_id = :s AND type = 'LINK_LOST' AND closed_at IS NULL
                  """)
              .param("t", ts(at))
              .param("s", siteId)
              .update();
          jdbc.sql("UPDATE region SET link_state = 'UP' WHERE region_id = :r")
              .param("r", regionId)
              .update();
        });
    metrics.counter("scats.status.link.restored").increment();
  }

  @Override
  public void detectorFault(String siteId, String detectorId, String flag, Instant at) {
    tx.executeWithoutResult(
        s -> {
          jdbc.sql(
                  """
                  INSERT INTO alert (alert_id, site_id, type, severity, detail, opened_at)
                  VALUES (:id, :s, :type, 'WARN', :d, :t) ON CONFLICT DO NOTHING
                  """)
              .param("id", UUID.randomUUID())
              .param("s", siteId)
              .param("type", "DETECTOR_" + flag)
              .param("d", detectorId)
              .param("t", ts(at))
              .update();
          refreshFaultCount(siteId);
        });
  }

  @Override
  public void detectorRecovered(String siteId, String detectorId, Instant at) {
    tx.executeWithoutResult(
        s -> {
          jdbc.sql(
                  """
                  UPDATE alert SET closed_at = :t WHERE site_id = :s AND detail = :d
                    AND type IN ('DETECTOR_STUCK', 'DETECTOR_DEAD') AND closed_at IS NULL
                  """)
              .param("t", ts(at))
              .param("s", siteId)
              .param("d", detectorId)
              .update();
          refreshFaultCount(siteId);
        });
  }

  private void refreshFaultCount(String siteId) {
    jdbc.sql(
            """
            UPDATE site_status SET faulty_detectors = (
              SELECT count(*) FROM alert WHERE site_id = :s AND closed_at IS NULL
                AND type IN ('DETECTOR_STUCK', 'DETECTOR_DEAD'))
            WHERE site_id = :s
            """)
        .param("s", siteId)
        .update();
  }
}
