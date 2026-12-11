package dev.johnlee.scatsdemo.siteapi.adapter;

import static dev.johnlee.scatsdemo.siteapi.adapter.Sql.instant;

import dev.johnlee.scatsdemo.siteapi.app.RegionRepository;
import dev.johnlee.scatsdemo.siteapi.domain.Mode;
import dev.johnlee.scatsdemo.siteapi.domain.Models.Region;
import dev.johnlee.scatsdemo.siteapi.domain.Models.RegionHealth;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Region persistence and health aggregation (sites by mode, open alerts). */
@Repository
class JdbcRegionRepository implements RegionRepository {

  private final JdbcClient jdbc;

  JdbcRegionRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public List<Region> list() {
    return jdbc.sql(
            """
            SELECT r.region_id, r.name, r.link_state, r.last_heartbeat_at,
                   (SELECT count(*) FROM site s WHERE s.region_id = r.region_id) AS site_count
            FROM region r ORDER BY r.region_id
            """)
        .query(
            (rs, n) ->
                new Region(
                    rs.getString("region_id"),
                    rs.getString("name"),
                    rs.getString("link_state"),
                    instant(rs, "last_heartbeat_at"),
                    rs.getInt("site_count")))
        .list();
  }

  @Override
  public boolean exists(String regionId) {
    return jdbc.sql("SELECT EXISTS (SELECT 1 FROM region WHERE region_id = :id)")
        .param("id", regionId)
        .query(Boolean.class)
        .single();
  }

  @Override
  public void insert(String regionId, String name) {
    jdbc.sql("INSERT INTO region (region_id, name) VALUES (:id, :name)")
        .param("id", regionId)
        .param("name", name)
        .update();
  }

  @Override
  public boolean delete(String regionId) {
    return jdbc.sql("DELETE FROM region WHERE region_id = :id").param("id", regionId).update() == 1;
  }

  @Override
  public Optional<RegionHealth> health(String regionId) {
    var region =
        jdbc.sql("SELECT link_state, last_heartbeat_at FROM region WHERE region_id = :id")
            .param("id", regionId)
            .query(
                (rs, n) ->
                    new Object[] {rs.getString("link_state"), instant(rs, "last_heartbeat_at")})
            .optional();
    if (region.isEmpty()) {
      return Optional.empty();
    }
    Map<Mode, Integer> byMode = new EnumMap<>(Mode.class);
    for (Mode m : Mode.values()) {
      byMode.put(m, 0);
    }
    jdbc.sql(
            """
            SELECT st.mode, count(*) AS n FROM site s JOIN site_status st USING (site_id)
            WHERE s.region_id = :id GROUP BY st.mode
            """)
        .param("id", regionId)
        .query((rs, n) -> Map.entry(Mode.valueOf(rs.getString("mode")), rs.getInt("n")))
        .list()
        .forEach(e -> byMode.put(e.getKey(), e.getValue()));
    int openAlerts =
        jdbc.sql(
                """
                SELECT count(*) FROM alert a JOIN site s USING (site_id)
                WHERE s.region_id = :id AND a.closed_at IS NULL
                """)
            .param("id", regionId)
            .query(Integer.class)
            .single();
    Object[] r = region.get();
    return Optional.of(
        new RegionHealth(regionId, (String) r[0], (java.time.Instant) r[1], byMode, openAlerts));
  }
}
