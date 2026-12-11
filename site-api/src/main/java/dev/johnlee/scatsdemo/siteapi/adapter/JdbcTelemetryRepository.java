package dev.johnlee.scatsdemo.siteapi.adapter;

import static dev.johnlee.scatsdemo.siteapi.adapter.Sql.instant;
import static dev.johnlee.scatsdemo.siteapi.adapter.Sql.ts;

import dev.johnlee.scatsdemo.siteapi.app.TelemetryRepository;
import dev.johnlee.scatsdemo.siteapi.domain.Models.Actor;
import dev.johnlee.scatsdemo.siteapi.domain.Models.Alert;
import dev.johnlee.scatsdemo.siteapi.domain.Models.CountPoint;
import dev.johnlee.scatsdemo.siteapi.domain.TimeRange;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Hot telemetry queries: counts use partition pruning on interval_start plus a window function for
 * the rolling 15-minute average; open alerts use the partial index.
 */
@Repository
class JdbcTelemetryRepository implements TelemetryRepository {

  private final JdbcClient jdbc;

  JdbcTelemetryRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public boolean detectorExists(String detectorId) {
    return jdbc.sql("SELECT EXISTS (SELECT 1 FROM detector WHERE detector_id = :id)")
        .param("id", detectorId)
        .query(Boolean.class)
        .single();
  }

  @Override
  public List<CountPoint> counts(String detectorId, TimeRange range, int intervalSeconds) {
    return jdbc.sql(
            """
            SELECT interval_start, interval_seconds, volume, occupancy_pct, ds, quality_flag,
                   avg(volume) OVER (ORDER BY interval_start
                                     RANGE BETWEEN interval '14 minutes' PRECEDING AND CURRENT ROW) AS rolling
            FROM detector_count
            WHERE detector_id = :d AND interval_seconds = :i
              AND interval_start >= :from AND interval_start < :to
            ORDER BY interval_start
            """)
        .param("d", detectorId)
        .param("i", intervalSeconds)
        .param("from", ts(range.from()))
        .param("to", ts(range.to()))
        .query(
            (rs, n) ->
                new CountPoint(
                    instant(rs, "interval_start"),
                    rs.getInt("interval_seconds"),
                    rs.getInt("volume"),
                    rs.getBigDecimal("occupancy_pct"),
                    rs.getBigDecimal("ds"),
                    rs.getString("quality_flag"),
                    rs.getBigDecimal("rolling").setScale(2, RoundingMode.HALF_UP)))
        .list();
  }

  @Override
  public List<Alert> alerts(boolean openOnly, String siteId, String regionId, int limit) {
    StringBuilder sql =
        new StringBuilder("SELECT a.* FROM alert a JOIN site s USING (site_id) WHERE true");
    Map<String, Object> params = new LinkedHashMap<>();
    if (openOnly) {
      sql.append(" AND a.closed_at IS NULL");
    }
    if (siteId != null) {
      sql.append(" AND a.site_id = :site");
      params.put("site", siteId);
    }
    if (regionId != null) {
      sql.append(" AND s.region_id = :region");
      params.put("region", regionId);
    }
    sql.append(" ORDER BY a.opened_at DESC LIMIT :limit");
    params.put("limit", limit);
    return jdbc.sql(sql.toString()).params(params).query(JdbcTelemetryRepository::alert).list();
  }

  @Override
  public Optional<Alert> alert(UUID alertId) {
    return jdbc.sql("SELECT * FROM alert WHERE alert_id = :id")
        .param("id", alertId)
        .query(JdbcTelemetryRepository::alert)
        .optional();
  }

  @Override
  public boolean acknowledge(UUID alertId, String comment, Actor actor, Instant at) {
    return jdbc.sql(
                """
                UPDATE alert SET acknowledged_at = :at, acknowledged_by = :name,
                       acknowledged_by_sub = :sub, ack_comment = :comment
                WHERE alert_id = :id AND acknowledged_at IS NULL
                """)
            .param("at", ts(at))
            .param("name", actor.name())
            .param("sub", actor.sub())
            .param("comment", comment)
            .param("id", alertId)
            .update()
        == 1;
  }

  private static Alert alert(ResultSet rs, int n) throws SQLException {
    return new Alert(
        rs.getObject("alert_id", UUID.class),
        rs.getString("site_id"),
        rs.getString("type"),
        rs.getString("severity"),
        rs.getString("detail"),
        instant(rs, "opened_at"),
        instant(rs, "closed_at"),
        instant(rs, "acknowledged_at"),
        rs.getString("acknowledged_by"),
        rs.getString("ack_comment"));
  }

  @Override
  public void maintainPartitions() {
    jdbc.sql("SELECT maintain_detector_count_partitions()").query().singleValue();
  }
}
