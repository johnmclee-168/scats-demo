package dev.johnlee.scatsdemo.statusprocessor;

import static org.assertj.core.api.Assertions.assertThat;

import dev.johnlee.scatsdemo.events.ControllerEvent;
import dev.johnlee.scatsdemo.events.DetectorCount;
import dev.johnlee.scatsdemo.events.Heartbeat;
import dev.johnlee.scatsdemo.statusprocessor.adapter.Housekeeping;
import dev.johnlee.scatsdemo.statusprocessor.adapter.JdbcStatusSink;
import dev.johnlee.scatsdemo.statusprocessor.adapter.SiteModeGauges;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/**
 * JdbcStatusSink against PostGIS with site-api's migrations: duplicate events change nothing,
 * 15-minute buckets merge, link loss and recovery move mode, alerts and region state, late
 * controller events are ignored, detector faults keep the faulty count, housekeeping runs.
 */
@Testcontainers
class JdbcStatusSinkIntegrationTest {

  @Container
  static final PostgreSQLContainer<?> PG =
      new PostgreSQLContainer<>(
          DockerImageName.parse("postgis/postgis:16-3.5").asCompatibleSubstituteFor("postgres"));

  static JdbcClient jdbc;
  static JdbcStatusSink sink;
  static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.MINUTES);

  @BeforeAll
  static void setUp() {
    var ds = new PGSimpleDataSource();
    ds.setUrl(PG.getJdbcUrl());
    ds.setUser(PG.getUsername());
    ds.setPassword(PG.getPassword());
    Flyway.configure().dataSource(ds).locations("classpath:migration").load().migrate();
    jdbc = JdbcClient.create(ds);
    sink =
        new JdbcStatusSink(
            jdbc,
            new TransactionTemplate(new DataSourceTransactionManager(ds)),
            new SimpleMeterRegistry());
  }

  static DetectorCount count(String id, String detector, Instant minute, int volume, double occ) {
    return new DetectorCount(
        id,
        "R01-S001",
        "R01",
        minute.plusSeconds(60),
        minute,
        detector,
        minute,
        60,
        volume,
        occ,
        null);
  }

  int volume(String detector, int seconds, Instant start) {
    return jdbc.sql(
            "SELECT volume FROM detector_count WHERE detector_id = :d AND interval_seconds = :s AND interval_start = :t")
        .param("d", detector)
        .param("s", seconds)
        .param("t", JdbcStatusSinkTestSupport.ts(start))
        .query(Integer.class)
        .single();
  }

  @Test
  void counts_duplicatesIgnoredAndFifteenMinuteBucketMerged() {
    Instant m1 = NOW.minus(30, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.HOURS);
    String d = "R01-S001-A1-D1";
    String e1 = UUID.randomUUID().toString();
    assertThat(sink.recordCount(count(e1, d, m1, 10, 20.0), new BigDecimal("0.400"), "OK"))
        .isTrue();
    assertThat(sink.recordCount(count(e1, d, m1, 10, 20.0), new BigDecimal("0.400"), "OK"))
        .isFalse();
    assertThat(
            sink.recordCount(
                count(UUID.randomUUID().toString(), d, m1.plusSeconds(60), 5, 40.0),
                new BigDecimal("0.800"),
                "OK"))
        .isTrue();
    assertThat(volume(d, 60, m1)).isEqualTo(10);
    assertThat(volume(d, 900, m1)).isEqualTo(15);
    var row =
        jdbc.sql(
                "SELECT occupancy_pct, ds, samples FROM detector_count WHERE detector_id = :d AND interval_seconds = 900 AND interval_start = :t")
            .param("d", d)
            .param("t", JdbcStatusSinkTestSupport.ts(m1))
            .query()
            .singleRow();
    assertThat((BigDecimal) row.get("occupancy_pct")).isEqualByComparingTo("30.00");
    assertThat((BigDecimal) row.get("ds")).isEqualByComparingTo("0.600");
    assertThat(row.get("samples")).isEqualTo(2);
    // non-strategic detector: no DS stored; unknown detector: nothing stored
    assertThat(
            sink.recordCount(
                count(UUID.randomUUID().toString(), "R01-S001-A2-D2", m1, 3, 3.0),
                BigDecimal.ONE,
                "OK"))
        .isTrue();
    assertThat(
            jdbc.sql(
                    "SELECT ds FROM detector_count WHERE detector_id = 'R01-S001-A2-D2' AND interval_seconds = 60")
                .query()
                .listOfRows()
                .getFirst()
                .get("ds"))
        .isNull();
    assertThat(
            sink.recordCount(
                count(UUID.randomUUID().toString(), "NOPE", m1, 1, 1.0), BigDecimal.ONE, "OK"))
        .isFalse();
  }

  @Test
  void linkLossAndRecovery() {
    String site = "R03-S040";
    assertThat(
            sink.recordHeartbeat(
                new Heartbeat(UUID.randomUUID().toString(), site, "R03", NOW, NOW, 1)))
        .isTrue();
    assertThat(sink.linkLost(site, "R03", NOW.plusSeconds(31))).isTrue();
    assertThat(sink.linkLost(site, "R03", NOW.plusSeconds(36))).isTrue(); // alert stays single
    assertThat(
            jdbc.sql("SELECT mode FROM site_status WHERE site_id = :s")
                .param("s", site)
                .query(String.class)
                .single())
        .isEqualTo("FLEXILINK");
    assertThat(
            jdbc.sql(
                    "SELECT count(*) FROM alert WHERE site_id = :s AND type = 'LINK_LOST' AND closed_at IS NULL")
                .param("s", site)
                .query(Integer.class)
                .single())
        .isEqualTo(1);
    sink.linkRestored(site, "R03", NOW.plusSeconds(90));
    assertThat(
            jdbc.sql("SELECT mode FROM site_status WHERE site_id = :s")
                .param("s", site)
                .query(String.class)
                .single())
        .isEqualTo("MASTERLINK");
    assertThat(
            jdbc.sql("SELECT count(*) FROM alert WHERE site_id = :s AND closed_at IS NOT NULL")
                .param("s", site)
                .query(Integer.class)
                .single())
        .isEqualTo(1);
    assertThat(
            jdbc.sql("SELECT link_state FROM region WHERE region_id = 'R03'")
                .query(String.class)
                .single())
        .isEqualTo("UP");
    assertThat(sink.linkLost("GONE", "R03", NOW)).isFalse();
    assertThat(
            sink.recordHeartbeat(
                new Heartbeat(UUID.randomUUID().toString(), "GONE", "R03", NOW, NOW, 1)))
        .isFalse();
  }

  @Test
  void controllerEvents_lateEventDoesNotOverwriteNewerMode() {
    String site = "R02-S020";
    var newer =
        new ControllerEvent(
            UUID.randomUUID().toString(),
            site,
            "R02",
            NOW.plusSeconds(20),
            NOW,
            "MODE_CHANGE",
            "MASTERLINK",
            "ISOLATED",
            null);
    var older =
        new ControllerEvent(
            UUID.randomUUID().toString(),
            site,
            "R02",
            NOW.plusSeconds(10),
            NOW,
            "MODE_CHANGE",
            "MASTERLINK",
            "FLASH",
            null);
    assertThat(sink.recordControllerEvent(newer)).isTrue();
    assertThat(sink.recordControllerEvent(older)).isFalse();
    assertThat(sink.recordControllerEvent(newer)).isFalse();
    assertThat(
            jdbc.sql("SELECT mode FROM site_status WHERE site_id = :s")
                .param("s", site)
                .query(String.class)
                .single())
        .isEqualTo("ISOLATED");
    var alarm =
        new ControllerEvent(
            UUID.randomUUID().toString(), site, "R02", NOW, NOW, "ALARM", null, null, "door open");
    assertThat(sink.recordControllerEvent(alarm)).isTrue();
  }

  @Test
  void modeChangeAlerts_degradedModeOpensOneAlertAtATimeAndMasterlinkClosesIt() {
    String site = "R03-S021";
    assertThat(sink.recordControllerEvent(modeChange(site, "FLASH", NOW.plusSeconds(100))))
        .isTrue();
    assertThat(openModeAlerts(site)).containsExactly("CRITICAL FLASH");

    assertThat(sink.recordControllerEvent(modeChange(site, "ISOLATED", NOW.plusSeconds(110))))
        .isTrue();
    assertThat(openModeAlerts(site)).containsExactly("WARN ISOLATED");

    // A late FLEXILINK (older than ISOLATED) changes nothing, alerts included.
    assertThat(sink.recordControllerEvent(modeChange(site, "FLEXILINK", NOW.plusSeconds(105))))
        .isFalse();
    assertThat(openModeAlerts(site)).containsExactly("WARN ISOLATED");

    assertThat(sink.recordControllerEvent(modeChange(site, "MASTERLINK", NOW.plusSeconds(120))))
        .isTrue();
    assertThat(openModeAlerts(site)).isEmpty();
    assertThat(
            jdbc.sql(
                    "SELECT count(*) FROM alert WHERE site_id = :s AND type = 'MODE_CHANGE'"
                        + " AND closed_at IS NOT NULL")
                .param("s", site)
                .query(Long.class)
                .single())
        .isEqualTo(2L);
  }

  @Test
  void siteModeGauges_countSitesPerModeForSeededRegionsOnly() {
    var registry = new SimpleMeterRegistry();
    var gauges = new SiteModeGauges(jdbc, registry);
    gauges.refresh();
    double total =
        List.of("MASTERLINK", "FLEXILINK", "ISOLATED", "FLASH").stream()
            .mapToDouble(m -> sites(registry, "R01", m))
            .sum();
    assertThat(total).isEqualTo(40);
    double flashBefore = sites(registry, "R01", "FLASH");

    assertThat(sink.recordControllerEvent(modeChange("R01-S040", "FLASH", NOW.plusSeconds(500))))
        .isTrue();
    jdbc.sql("INSERT INTO region (region_id, name) VALUES ('ITX', 'not seeded')").update();
    jdbc.sql(
            """
            INSERT INTO site (site_id, region_id, name, geom)
            VALUES ('ITX-S1', 'ITX', 'x', ST_SetSRID(ST_MakePoint(150, -33), 4326))
            """)
        .update();
    jdbc.sql(
            """
            INSERT INTO site_status (site_id, mode, mode_since, last_event_time)
            VALUES ('ITX-S1', 'FLASH', now(), now())
            """)
        .update();
    gauges.refresh();

    assertThat(sites(registry, "R01", "FLASH")).isEqualTo(flashBefore + 1);
    assertThat(registry.find("scats.status.sites").tag("region", "ITX").gauges()).isEmpty();
  }

  @Test
  void counters_existAtZeroBeforeTheFirstEvent() {
    var registry = new SimpleMeterRegistry();
    new JdbcStatusSink(jdbc, new TransactionTemplate(new DataSourceTransactionManager()), registry);
    assertThat(registry.get("scats.status.mode.changes").counter().count()).isZero();
    assertThat(
            registry.get("scats.status.mode.alerts").tag("severity", "CRITICAL").counter().count())
        .isZero();
    assertThat(registry.get("scats.status.link.lost").counter().count()).isZero();
  }

  private static double sites(SimpleMeterRegistry registry, String region, String mode) {
    return registry
        .get("scats.status.sites")
        .tag("region", region)
        .tag("mode", mode)
        .gauge()
        .value();
  }

  private static ControllerEvent modeChange(String site, String mode, Instant at) {
    return new ControllerEvent(
        UUID.randomUUID().toString(), site, "R03", at, at, "MODE_CHANGE", null, mode, null);
  }

  private List<String> openModeAlerts(String site) {
    return jdbc.sql(
            "SELECT severity || ' ' || detail FROM alert WHERE site_id = :s"
                + " AND type = 'MODE_CHANGE' AND closed_at IS NULL")
        .param("s", site)
        .query(String.class)
        .list();
  }

  @Test
  void detectorFaultsAndRecoveryMaintainFaultyCount() {
    String site = "R02-S005";
    sink.detectorFault(site, "R02-S005-A1-D1", "STUCK", NOW);
    sink.detectorFault(site, "R02-S005-A1-D1", "STUCK", NOW);
    sink.detectorFault(site, "R02-S005-A2-D1", "DEAD", NOW);
    assertThat(
            jdbc.sql("SELECT faulty_detectors FROM site_status WHERE site_id = :s")
                .param("s", site)
                .query(Integer.class)
                .single())
        .isEqualTo(2);
    sink.detectorRecovered(site, "R02-S005-A1-D1", NOW.plusSeconds(60));
    assertThat(
            jdbc.sql("SELECT faulty_detectors FROM site_status WHERE site_id = :s")
                .param("s", site)
                .query(Integer.class)
                .single())
        .isEqualTo(1);
    sink.recordCycle(
        new dev.johnlee.scatsdemo.events.CycleReport(
            UUID.randomUUID().toString(), site, "R02", NOW, NOW, 90, 0.45));
    assertThat(
            jdbc.sql("SELECT green_ratio FROM site_status WHERE site_id = :s")
                .param("s", site)
                .query(BigDecimal.class)
                .single())
        .isEqualByComparingTo("0.450");
    assertThat(new Housekeeping(jdbc).purgeProcessedEvents()).isGreaterThanOrEqualTo(0);
  }
}
