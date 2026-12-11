package dev.johnlee.scatsdemo.siteapi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.johnlee.scatsdemo.siteapi.app.LgaLookup;
import dev.johnlee.scatsdemo.siteapi.web.ClaimsAuthorities;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/**
 * site-api against a real PostGIS (Testcontainers): Flyway schema and seed, spatial queries (GiST
 * bbox, KNN), keyset paging, one-query site detail, optimistic locking, idempotent notes with a
 * single audit record, the counts window function, partitions and async LGA enrichment.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class SiteApiIntegrationTest {

  @Container @ServiceConnection
  static final PostgreSQLContainer<?> PG =
      new PostgreSQLContainer<>(
          DockerImageName.parse("postgis/postgis:16-3.5").asCompatibleSubstituteFor("postgres"));

  @Autowired MockMvc mvc;
  @Autowired JdbcClient jdbc;
  @Autowired ObjectMapper json;
  @MockitoBean JwtDecoder jwtDecoder;
  @MockitoBean LgaLookup lgaLookup;

  @BeforeEach
  void lga() {
    when(lgaLookup.lgaAt(any())).thenReturn("Test LGA");
  }

  static JwtRequestPostProcessor as(String role) {
    Map<String, Object> claims =
        Map.of(
            "sub",
            role + "-sub",
            "preferred_username",
            role,
            "scope",
            "sites:read notes:write",
            "realm_access",
            Map.of("roles", List.of(role)));
    return jwt()
        .jwt(j -> j.claims(c -> c.putAll(claims)))
        .authorities(new ClaimsAuthorities("").from(claims));
  }

  JsonNode body(org.springframework.test.web.servlet.ResultActions r) throws Exception {
    return json.readTree(r.andReturn().getResponse().getContentAsString());
  }

  @Test
  void seed_matchesTheDocumentedNetwork() {
    assertThat(
            jdbc.sql("SELECT count(*) FROM site WHERE site_id ~ '^R0[1-3]-S'")
                .query(Integer.class)
                .single())
        .isEqualTo(120);
    assertThat(
            jdbc.sql("SELECT count(*) FROM detector WHERE detector_id ~ '^R0[1-3]-S'")
                .query(Integer.class)
                .single())
        .isEqualTo(720);
    assertThat(
            jdbc.sql(
                    "SELECT count(*) FROM detector WHERE is_strategic AND detector_id ~ '^R0[1-3]-S'")
                .query(Integer.class)
                .single())
        .isEqualTo(480);
  }

  @Test
  void bbox_returnsOnlySitesInsideAndPagesWithKeyset() throws Exception {
    String bbox = "150.97,-33.84,151.03,-33.79";
    Set<String> seen = new HashSet<>();
    String cursor = null;
    int pages = 0;
    do {
      var req = get("/v1/sites").param("bbox", bbox).param("limit", "15").with(as("viewer"));
      if (cursor != null) {
        req.param("cursor", cursor);
      }
      JsonNode page = body(mvc.perform(req).andExpect(status().isOk()));
      page.get("items")
          .forEach(
              i -> {
                assertThat(i.get("regionId").asText()).isEqualTo("R01");
                assertThat(i.get("lon").asDouble()).isBetween(150.97, 151.03);
                assertThat(seen.add(i.get("siteId").asText())).isTrue();
              });
      cursor = page.get("nextCursor").isNull() ? null : page.get("nextCursor").asText();
      pages++;
    } while (cursor != null);
    assertThat(seen).hasSize(40);
    assertThat(pages).isEqualTo(3);
  }

  @Test
  void nearest_ordersByDistance() throws Exception {
    JsonNode sites =
        body(
            mvc.perform(
                get("/v1/sites/nearest")
                    .param("lat", "-33.88")
                    .param("lon", "151.2")
                    .param("k", "4")
                    .with(as("viewer"))));
    assertThat(sites).hasSize(4);
    double previous = -1;
    for (JsonNode s : sites) {
      assertThat(s.get("regionId").asText()).isEqualTo("R02");
      double d = Math.hypot(s.get("lat").asDouble() + 33.88, s.get("lon").asDouble() - 151.2);
      assertThat(d).isGreaterThanOrEqualTo(previous);
      previous = d;
    }
  }

  @Test
  void acknowledgeAlert_firstWinsIsAuditedOnceAndShowsInTheAlertList() throws Exception {
    UUID id = UUID.randomUUID();
    jdbc.sql(
            """
            INSERT INTO alert (alert_id, site_id, type, severity, detail, opened_at)
            VALUES (:id, 'R01-S002', 'MODE_CHANGE', 'CRITICAL', 'FLASH', now())
            """)
        .param("id", id)
        .update();
    String path = "/v1/alerts/" + id + "/acknowledgement";
    mvc.perform(
            put(path)
                .with(as("operator"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"comment\":\"crew on site\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.acknowledgedBy").value("operator"))
        .andExpect(jsonPath("$.ackComment").value("crew on site"))
        .andExpect(jsonPath("$.closedAt").doesNotExist());
    mvc.perform(
            put(path)
                .with(as("admin"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"comment\":\"second\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.acknowledgedBy").value("operator"))
        .andExpect(jsonPath("$.ackComment").value("crew on site"));
    assertThat(
            jdbc.sql(
                    "SELECT count(*) FROM audit_log WHERE target = :t AND action = 'alert.acknowledge'")
                .param("t", "alert:" + id)
                .query(Long.class)
                .single())
        .isEqualTo(1L);
    mvc.perform(get("/v1/alerts").param("siteId", "R01-S002").with(as("viewer")))
        .andExpect(jsonPath("$[?(@.alertId == '" + id + "')].acknowledgedBy").value("operator"));
    mvc.perform(put("/v1/alerts/" + UUID.randomUUID() + "/acknowledgement").with(as("operator")))
        .andExpect(status().isNotFound());
    mvc.perform(put(path).with(as("viewer"))).andExpect(status().isForbidden());
  }

  @Test
  void detail_hasApproachesAndDetectorsAndETag() throws Exception {
    JsonNode detail =
        body(
            // Version 1: V3__real_intersections moved the seeded site, so its representation
            // changed.
            mvc.perform(get("/v1/sites/R01-S001").with(as("viewer")))
                .andExpect(header().string("ETag", "\"1\"")));
    assertThat(detail.get("approaches")).hasSize(4);
    int detectors = 0;
    for (JsonNode a : detail.get("approaches")) {
      detectors += a.get("detectors").size();
    }
    assertThat(detectors).isEqualTo(6);
  }

  @Test
  void createRenameDelete_withOptimisticLockingAndLgaEnrichment() throws Exception {
    String id = "IT-" + UUID.randomUUID().toString().substring(0, 8);
    mvc.perform(
            post("/v1/regions")
                .with(as("admin"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"regionId\":\"" + id + "\",\"name\":\"it\"}"))
        .andExpect(status().isCreated());
    String site = id + "-S1";
    String body =
        """
        {"siteId":"%1$s","regionId":"%2$s","name":"it site","lat":-33.81,"lon":151.0,
         "approaches":[{"approachId":"%1$s-A1","direction":"N","detectors":[{"detectorId":"%1$s-A1-D1","strategic":true}]}]}
        """
            .formatted(site, id);
    mvc.perform(
            post("/v1/sites")
                .with(as("admin"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.site.mode").value("MASTERLINK"));
    mvc.perform(
            post("/v1/sites")
                .with(as("admin"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isConflict());

    // Polls null-safely (coalesce): single() rejects a NULL column value.
    String lga = "";
    for (int i = 0; i < 150 && lga.isEmpty(); i++) {
      lga =
          jdbc.sql("SELECT coalesce(lga, '') FROM site WHERE site_id = :s")
              .param("s", site)
              .query(String.class)
              .single();
      Thread.sleep(100);
    }
    assertThat(lga).isEqualTo("Test LGA");

    mvc.perform(
            patch("/v1/sites/" + site)
                .header("If-Match", "\"0\"")
                .with(as("admin"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"renamed\"}"))
        .andExpect(status().isOk())
        .andExpect(header().string("ETag", "\"1\""));
    mvc.perform(
            patch("/v1/sites/" + site)
                .header("If-Match", "\"0\"")
                .with(as("admin"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"again\"}"))
        .andExpect(status().isPreconditionFailed());

    mvc.perform(delete("/v1/regions/" + id).with(as("admin"))).andExpect(status().isNoContent());
    mvc.perform(get("/v1/sites/" + site).with(as("viewer"))).andExpect(status().isNotFound());
  }

  @Test
  void notes_areIdempotentWithOneAuditRecord() throws Exception {
    String key = "it-" + UUID.randomUUID();
    var req =
        post("/v1/sites/R03-S001/notes")
            .header("Idempotency-Key", key)
            .with(as("operator"))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"text\":\"checked loops\"}");
    String first = body(mvc.perform(req).andExpect(status().isCreated())).get("noteId").asText();
    String second = body(mvc.perform(req).andExpect(status().isOk())).get("noteId").asText();
    assertThat(second).isEqualTo(first);
    assertThat(
            jdbc.sql(
                    "SELECT count(*) FROM audit_log WHERE action = 'note.create' AND detail->>'noteId' = :id")
                .param("id", first)
                .query(Integer.class)
                .single())
        .isEqualTo(1);
    mvc.perform(
            post("/v1/sites/R03-S001/notes")
                .header("Idempotency-Key", key)
                .with(as("operator"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\"different\"}"))
        .andExpect(status().isConflict());
  }

  @Test
  void counts_rollingAverageAndAlerts() throws Exception {
    Instant start = Instant.now().truncatedTo(ChronoUnit.MINUTES).minus(10, ChronoUnit.MINUTES);
    String detector = "R02-S010-A1-D1";
    for (int i = 0; i < 3; i++) {
      jdbc.sql(
              """
          INSERT INTO detector_count (detector_id, interval_start, interval_seconds, volume, occupancy_pct)
          VALUES (:d, :t, 60, :v, 10) ON CONFLICT DO NOTHING
          """)
          .param("d", detector)
          .param("t", OffsetDateTime.ofInstant(start.plusSeconds(60L * i), ZoneOffset.UTC))
          .param("v", (i + 1) * 10)
          .update();
    }
    JsonNode counts =
        body(
            mvc.perform(
                    get("/v1/detectors/" + detector + "/counts")
                        .param("from", start.toString())
                        .with(as("viewer")))
                .andExpect(status().isOk()));
    assertThat(counts).hasSize(3);
    assertThat(counts.get(2).get("rollingAvgVolume").asDouble()).isEqualTo(20.0);
    mvc.perform(get("/v1/detectors/NOPE/counts").with(as("viewer")))
        .andExpect(status().isNotFound());

    jdbc.sql(
            "INSERT INTO alert (alert_id, site_id, type, severity, opened_at) VALUES (:id, 'R02-S010', 'LINK_LOST', 'CRITICAL', now())")
        .param("id", UUID.randomUUID())
        .update();
    mvc.perform(get("/v1/alerts").param("siteId", "R02-S010").with(as("viewer")))
        .andExpect(jsonPath("$[0].type").value("LINK_LOST"));
    mvc.perform(get("/v1/regions/R02/health").with(as("viewer")))
        .andExpect(jsonPath("$.openAlerts").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)));
  }

  @Test
  void partitions_existForTodayAndDefaultStaysEmpty() {
    jdbc.sql("SELECT maintain_detector_count_partitions()").query().singleValue();
    String today = OffsetDateTime.now(ZoneOffset.UTC).toLocalDate().toString().replace("-", "");
    assertThat(
            jdbc.sql("SELECT count(*) FROM pg_class WHERE relname = :n")
                .param("n", "detector_count_" + today)
                .query(Integer.class)
                .single())
        .isEqualTo(1);
    assertThat(
            jdbc.sql("SELECT count(*) FROM detector_count_default").query(Integer.class).single())
        .isZero();
  }
}
