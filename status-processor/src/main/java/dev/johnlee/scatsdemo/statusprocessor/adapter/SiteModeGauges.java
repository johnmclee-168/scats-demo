package dev.johnlee.scatsdemo.statusprocessor.adapter;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Sites per operating mode for each seeded region (ids {@code R01}..{@code R99}), read from {@code
 * site_status} every 15 s and exported as the gauge {@code scats.status.sites{region,mode}}. Lets
 * Grafana show live FLEXILINK / ISOLATED / FLASH counts (for example during a link-loss drill or a
 * signal-mode injection). Temporary e2e regions are left out so they do not leave stale series.
 */
@Component
public class SiteModeGauges {

  static final List<String> MODES = List.of("MASTERLINK", "FLEXILINK", "ISOLATED", "FLASH");

  private final JdbcClient jdbc;
  private final MeterRegistry registry;
  private final Map<String, AtomicInteger> values = new ConcurrentHashMap<>();

  public SiteModeGauges(JdbcClient jdbc, MeterRegistry registry) {
    this.jdbc = jdbc;
    this.registry = registry;
  }

  @Scheduled(
      fixedDelayString = "${app.metrics.site-modes-interval:PT15S}",
      initialDelayString = "${app.metrics.site-modes-initial-delay:PT5S}")
  public void refresh() {
    Map<String, Integer> counts = new ConcurrentHashMap<>();
    jdbc.sql(
            """
            SELECT s.region_id, st.mode, count(*) AS n
            FROM site_status st JOIN site s USING (site_id)
            WHERE s.region_id ~ '^R[0-9]{2}$'
            GROUP BY s.region_id, st.mode
            """)
        .query(
            rs -> {
              counts.put(key(rs.getString("region_id"), rs.getString("mode")), rs.getInt("n"));
            });
    counts.keySet().stream().map(k -> k.split("\\|")[0]).distinct().forEach(this::ensureRegion);
    values.forEach((k, v) -> v.set(counts.getOrDefault(k, 0)));
  }

  /** Current value for a region and mode (for tests); -1 when the region is not tracked. */
  int value(String region, String mode) {
    AtomicInteger v = values.get(key(region, mode));
    return v == null ? -1 : v.get();
  }

  private void ensureRegion(String region) {
    for (String mode : MODES) {
      values.computeIfAbsent(
          key(region, mode),
          k -> {
            AtomicInteger v = new AtomicInteger();
            Gauge.builder("scats.status.sites", v, AtomicInteger::get)
                .description("Sites per operating mode in a seeded region")
                .tags("region", region, "mode", mode)
                .register(registry);
            return v;
          });
    }
  }

  private static String key(String region, String mode) {
    return region + "|" + mode;
  }
}
