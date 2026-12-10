package dev.johnlee.scatsdemo.insightsapi;

import static org.assertj.core.api.Assertions.assertThat;

import dev.johnlee.scatsdemo.insightsapi.adapter.PostgresQueryEngine;
import dev.johnlee.scatsdemo.insightsapi.domain.QueryExecution;
import dev.johnlee.scatsdemo.insightsapi.domain.QueryTemplate;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.concurrent.Executors;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/**
 * Local engine on PostGIS with site-api's schema: T1, T2 and T4 run asynchronously and return rows.
 */
@Testcontainers
class PostgresQueryEngineIntegrationTest {

  @Container
  static final PostgreSQLContainer<?> PG =
      new PostgreSQLContainer<>(
          DockerImageName.parse("postgis/postgis:16-3.5").asCompatibleSubstituteFor("postgres"));

  static JdbcClient jdbc;
  static PostgresQueryEngine engine;
  static final LocalDate TODAY = LocalDate.now(ZoneOffset.UTC);

  @BeforeAll
  static void setUp() {
    var ds = new PGSimpleDataSource();
    ds.setUrl(PG.getJdbcUrl());
    ds.setUser(PG.getUsername());
    ds.setPassword(PG.getPassword());
    Flyway.configure().dataSource(ds).locations("classpath:migration").load().migrate();
    jdbc = JdbcClient.create(ds);
    engine = new PostgresQueryEngine(jdbc, Executors.newSingleThreadExecutor(), Clock.systemUTC());
    // 15-minute rows at 07:00 Sydney today for two R01 sites; one STUCK minute row.
    OffsetDateTime peak =
        TODAY.atTime(7, 0).atZone(java.time.ZoneId.of("Australia/Sydney")).toOffsetDateTime();
    insert("R01-S001-A1-D1", peak, 900, 100, 80.0, 1.2, "OK");
    insert("R01-S002-A1-D1", peak, 900, 50, 10.0, 0.2, "OK");
    insert(
        "R01-S003-A1-D1",
        OffsetDateTime.now(ZoneOffset.UTC).withSecond(0).withNano(0).minusMinutes(5),
        60,
        12,
        37.0,
        null,
        "STUCK");
  }

  static void insert(String d, OffsetDateTime t, int s, int v, double occ, Double ds, String flag) {
    jdbc.sql(
            "INSERT INTO detector_count (detector_id, interval_start, interval_seconds, volume, occupancy_pct, ds, quality_flag) VALUES (:d,:t,:s,:v,:o,:ds,:f)")
        .param("d", d)
        .param("t", t)
        .param("s", s)
        .param("v", v)
        .param("o", occ)
        .param("ds", ds)
        .param("f", flag)
        .update();
  }

  static QueryExecution run(QueryTemplate t, Map<String, String> params) throws Exception {
    String id = engine.start(t.validate(params));
    for (int i = 0; i < 100; i++) {
      var e = engine.get(id).orElseThrow();
      if (e.done()) {
        return e;
      }
      Thread.sleep(50);
    }
    throw new AssertionError("query did not finish");
  }

  @Test
  void t1_ranksCongestedSites() throws Exception {
    var e =
        run(
            QueryTemplate.T1,
            Map.of(
                "from", TODAY.minusDays(1).toString(), "to", TODAY.toString(), "regionId", "R01"));
    assertThat(e.status()).isEqualTo(QueryExecution.SUCCEEDED);
    assertThat(e.columns()).containsExactly("site_id", "region", "volume", "congestion_index");
    assertThat(e.rows().getFirst().getFirst()).isEqualTo("R01-S001");
  }

  @Test
  void t2_listsFaultyDetectors() throws Exception {
    var e = run(QueryTemplate.T2, Map.of("days", "1"));
    assertThat(e.rows()).extracting(r -> r.getFirst()).contains("R01-S003-A1-D1");
  }

  @Test
  void t4_bucketsDsAtPeakHours() throws Exception {
    var e =
        run(
            QueryTemplate.T4,
            Map.of(
                "from", TODAY.minusDays(1).toString(), "to", TODAY.toString(), "regionId", "R01"));
    assertThat(e.rows()).hasSize(2);
    assertThat(engine.supports(QueryTemplate.T3)).isFalse();
    assertThat(engine.get("unknown-id-0001")).isEmpty();
  }
}
