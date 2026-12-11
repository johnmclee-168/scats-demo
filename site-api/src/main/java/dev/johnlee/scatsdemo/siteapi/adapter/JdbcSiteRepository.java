package dev.johnlee.scatsdemo.siteapi.adapter;

import static dev.johnlee.scatsdemo.siteapi.adapter.Sql.instant;
import static dev.johnlee.scatsdemo.siteapi.adapter.Sql.ts;

import dev.johnlee.scatsdemo.siteapi.app.SiteRepository;
import dev.johnlee.scatsdemo.siteapi.domain.BoundingBox;
import dev.johnlee.scatsdemo.siteapi.domain.GeoPoint;
import dev.johnlee.scatsdemo.siteapi.domain.Mode;
import dev.johnlee.scatsdemo.siteapi.domain.Models.Approach;
import dev.johnlee.scatsdemo.siteapi.domain.Models.Detector;
import dev.johnlee.scatsdemo.siteapi.domain.Models.NewSite;
import dev.johnlee.scatsdemo.siteapi.domain.Models.SiteDetail;
import dev.johnlee.scatsdemo.siteapi.domain.Models.SitePage;
import dev.johnlee.scatsdemo.siteapi.domain.Models.SiteStatus;
import dev.johnlee.scatsdemo.siteapi.domain.Models.SiteSummary;
import dev.johnlee.scatsdemo.siteapi.domain.Paging;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Site persistence with native PostGIS SQL: bounding-box queries use the GiST index via {@code &&},
 * nearest-site queries use KNN ordering ({@code <->}), lists use keyset pagination, and site detail
 * is one join (no N+1).
 */
@Repository
class JdbcSiteRepository implements SiteRepository {

  private static final String SUMMARY_COLUMNS =
      """
      s.site_id, s.region_id, s.name, ST_Y(s.geom) AS lat, ST_X(s.geom) AS lon, s.lga,
      st.mode, st.mode_since, st.faulty_detectors, s.version,
      (SELECT count(*) FROM alert a WHERE a.site_id = s.site_id AND a.closed_at IS NULL) AS open_alerts
      """;

  private final JdbcClient jdbc;

  JdbcSiteRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public SitePage find(
      BoundingBox bbox, Mode mode, String regionId, String afterSiteId, int limit) {
    StringBuilder sql =
        new StringBuilder(
            "SELECT "
                + SUMMARY_COLUMNS
                + " FROM site s JOIN site_status st USING (site_id) WHERE true");
    Map<String, Object> params = new LinkedHashMap<>();
    if (bbox != null) {
      sql.append(" AND s.geom && ST_MakeEnvelope(:minLon, :minLat, :maxLon, :maxLat, 4326)");
      params.put("minLon", bbox.minLon());
      params.put("minLat", bbox.minLat());
      params.put("maxLon", bbox.maxLon());
      params.put("maxLat", bbox.maxLat());
    }
    if (mode != null) {
      sql.append(" AND st.mode = :mode");
      params.put("mode", mode.name());
    }
    if (regionId != null) {
      sql.append(" AND s.region_id = :regionId");
      params.put("regionId", regionId);
    }
    if (afterSiteId != null) {
      sql.append(" AND s.site_id > :after");
      params.put("after", afterSiteId);
    }
    sql.append(" ORDER BY s.site_id LIMIT :limit");
    params.put("limit", limit + 1);
    List<SiteSummary> rows = jdbc.sql(sql.toString()).params(params).query(this::summary).list();
    boolean more = rows.size() > limit;
    List<SiteSummary> page = more ? rows.subList(0, limit) : rows;
    return new SitePage(page, more ? Paging.encode(page.getLast().siteId()) : null);
  }

  @Override
  public List<SiteSummary> nearest(GeoPoint p, int k) {
    return jdbc.sql(
            "SELECT "
                + SUMMARY_COLUMNS
                + " FROM site s JOIN site_status st USING (site_id)"
                + " ORDER BY s.geom <-> ST_SetSRID(ST_MakePoint(:lon, :lat), 4326) LIMIT :k")
        .param("lon", p.lon())
        .param("lat", p.lat())
        .param("k", k)
        .query(this::summary)
        .list();
  }

  @Override
  public Optional<SiteDetail> detail(String siteId) {
    List<Map<String, Object>> rows =
        jdbc.sql(
                """
                SELECT a.approach_id, a.direction, d.detector_id, d.is_strategic
                FROM approach a LEFT JOIN detector d ON d.approach_id = a.approach_id
                WHERE a.site_id = :id ORDER BY a.approach_id, d.detector_id
                """)
            .param("id", siteId)
            .query()
            .listOfRows();
    Optional<SiteSummary> summary =
        jdbc.sql(
                "SELECT "
                    + SUMMARY_COLUMNS
                    + " FROM site s JOIN site_status st USING (site_id) WHERE s.site_id = :id")
            .param("id", siteId)
            .query(this::summary)
            .optional();
    return summary.map(s -> new SiteDetail(s, approaches(rows)));
  }

  private static List<Approach> approaches(List<Map<String, Object>> rows) {
    Map<String, List<Detector>> detectors = new LinkedHashMap<>();
    Map<String, String> directions = new LinkedHashMap<>();
    for (Map<String, Object> r : rows) {
      String approachId = (String) r.get("approach_id");
      directions.put(approachId, (String) r.get("direction"));
      List<Detector> list = detectors.computeIfAbsent(approachId, k -> new ArrayList<>());
      if (r.get("detector_id") != null) {
        list.add(new Detector((String) r.get("detector_id"), (Boolean) r.get("is_strategic")));
      }
    }
    return directions.entrySet().stream()
        .map(e -> new Approach(e.getKey(), e.getValue(), List.copyOf(detectors.get(e.getKey()))))
        .toList();
  }

  @Override
  public Optional<SiteStatus> status(String siteId) {
    return jdbc.sql("SELECT * FROM site_status WHERE site_id = :id")
        .param("id", siteId)
        .query(
            (rs, n) ->
                new SiteStatus(
                    rs.getString("site_id"),
                    Mode.valueOf(rs.getString("mode")),
                    instant(rs, "mode_since"),
                    instant(rs, "last_event_time"),
                    instant(rs, "last_heartbeat_at"),
                    rs.getInt("faulty_detectors")))
        .optional();
  }

  @Override
  public void insert(NewSite site) {
    jdbc.sql(
            """
            INSERT INTO site (site_id, region_id, name, geom)
            VALUES (:id, :region, :name, ST_SetSRID(ST_MakePoint(:lon, :lat), 4326))
            """)
        .param("id", site.siteId())
        .param("region", site.regionId())
        .param("name", site.name())
        .param("lon", site.location().lon())
        .param("lat", site.location().lat())
        .update();
    for (Approach a : site.approaches()) {
      jdbc.sql("INSERT INTO approach (approach_id, site_id, direction) VALUES (:a, :s, :d)")
          .param("a", a.approachId())
          .param("s", site.siteId())
          .param("d", a.direction())
          .update();
      for (Detector d : a.detectors()) {
        jdbc.sql(
                "INSERT INTO detector (detector_id, approach_id, is_strategic) VALUES (:d, :a, :st)")
            .param("d", d.detectorId())
            .param("a", a.approachId())
            .param("st", d.strategic())
            .update();
      }
    }
    jdbc.sql(
            """
            INSERT INTO site_status (site_id, mode, mode_since, last_event_time)
            VALUES (:id, 'MASTERLINK', now(), 'epoch'::timestamptz)
            """)
        .param("id", site.siteId())
        .update();
  }

  @Override
  public boolean exists(String siteId) {
    return jdbc.sql("SELECT EXISTS (SELECT 1 FROM site WHERE site_id = :id)")
        .param("id", siteId)
        .query(Boolean.class)
        .single();
  }

  @Override
  public boolean updateName(String siteId, String name, long expectedVersion) {
    return jdbc.sql(
                """
                UPDATE site SET name = :name, version = version + 1, updated_at = now()
                WHERE site_id = :id AND version = :version
                """)
            .param("name", name)
            .param("id", siteId)
            .param("version", expectedVersion)
            .update()
        == 1;
  }

  @Override
  public boolean delete(String siteId) {
    return jdbc.sql("DELETE FROM site WHERE site_id = :id").param("id", siteId).update() == 1;
  }

  @Override
  public Optional<GeoPoint> location(String siteId) {
    return jdbc.sql("SELECT ST_Y(geom) AS lat, ST_X(geom) AS lon FROM site WHERE site_id = :id")
        .param("id", siteId)
        .query((rs, n) -> new GeoPoint(rs.getDouble("lat"), rs.getDouble("lon")))
        .optional();
  }

  @Override
  public List<String> pendingLga(Instant checkedBefore, int limit) {
    return jdbc.sql(
            """
            SELECT site_id FROM site
            WHERE lga IS NULL AND (lga_checked_at IS NULL OR lga_checked_at < :before)
            ORDER BY lga_checked_at NULLS FIRST, site_id LIMIT :limit
            """)
        .param("before", ts(checkedBefore))
        .param("limit", limit)
        .query(String.class)
        .list();
  }

  @Override
  public void setLga(String siteId, String lga, Instant checkedAt) {
    jdbc.sql("UPDATE site SET lga = :lga, lga_checked_at = :at WHERE site_id = :id")
        .param("lga", lga)
        .param("at", ts(checkedAt))
        .param("id", siteId)
        .update();
  }

  @Override
  public void markLgaChecked(String siteId, Instant checkedAt) {
    jdbc.sql("UPDATE site SET lga_checked_at = :at WHERE site_id = :id")
        .param("at", ts(checkedAt))
        .param("id", siteId)
        .update();
  }

  private SiteSummary summary(ResultSet rs, int rowNum) throws SQLException {
    return new SiteSummary(
        rs.getString("site_id"),
        rs.getString("region_id"),
        rs.getString("name"),
        rs.getDouble("lat"),
        rs.getDouble("lon"),
        rs.getString("lga"),
        Mode.valueOf(rs.getString("mode")),
        instant(rs, "mode_since"),
        rs.getInt("faulty_detectors"),
        rs.getInt("open_alerts"),
        rs.getLong("version"));
  }
}
