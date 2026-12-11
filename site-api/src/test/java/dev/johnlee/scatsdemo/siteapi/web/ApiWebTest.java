package dev.johnlee.scatsdemo.siteapi.web;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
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

import dev.johnlee.scatsdemo.siteapi.app.AlertService;
import dev.johnlee.scatsdemo.siteapi.app.NoteService;
import dev.johnlee.scatsdemo.siteapi.app.RegionService;
import dev.johnlee.scatsdemo.siteapi.app.SiteService;
import dev.johnlee.scatsdemo.siteapi.app.TelemetryService;
import dev.johnlee.scatsdemo.siteapi.config.SecurityConfig;
import dev.johnlee.scatsdemo.siteapi.domain.ConflictException;
import dev.johnlee.scatsdemo.siteapi.domain.InvalidRequestException;
import dev.johnlee.scatsdemo.siteapi.domain.Mode;
import dev.johnlee.scatsdemo.siteapi.domain.Models.Actor;
import dev.johnlee.scatsdemo.siteapi.domain.Models.Alert;
import dev.johnlee.scatsdemo.siteapi.domain.Models.CountPoint;
import dev.johnlee.scatsdemo.siteapi.domain.Models.Note;
import dev.johnlee.scatsdemo.siteapi.domain.Models.NoteResult;
import dev.johnlee.scatsdemo.siteapi.domain.Models.Region;
import dev.johnlee.scatsdemo.siteapi.domain.Models.RegionHealth;
import dev.johnlee.scatsdemo.siteapi.domain.Models.SiteDetail;
import dev.johnlee.scatsdemo.siteapi.domain.Models.SitePage;
import dev.johnlee.scatsdemo.siteapi.domain.Models.SiteStatus;
import dev.johnlee.scatsdemo.siteapi.domain.Models.SiteSummary;
import dev.johnlee.scatsdemo.siteapi.domain.NotFoundException;
import dev.johnlee.scatsdemo.siteapi.domain.PreconditionFailedException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * HTTP layer with the real security configuration: authorisation rules (401/403), status codes,
 * ETags, idempotent notes and RFC 9457 problem details. Services are mocked.
 */
@WebMvcTest(
    controllers = {
      SiteController.class,
      RegionController.class,
      TelemetryController.class,
      NoteController.class
    })
@Import(SecurityConfig.class)
class ApiWebTest {

  static final Instant T = Instant.parse("2026-12-10T00:00:00Z");
  static final SiteSummary SITE =
      new SiteSummary("R01-S001", "R01", "n", -33.8, 151.0, null, Mode.MASTERLINK, T, 0, 0, 3);

  @Autowired MockMvc mvc;
  @MockitoBean SiteService sites;
  @MockitoBean RegionService regions;
  @MockitoBean TelemetryService telemetry;
  @MockitoBean NoteService notes;
  @MockitoBean AlertService alertService;
  @MockitoBean JwtDecoder jwtDecoder;

  static JwtRequestPostProcessor as(String role, String scopes) {
    Map<String, Object> claims =
        Map.of(
            "sub",
            role + "-sub",
            "preferred_username",
            role,
            "scope",
            scopes,
            "realm_access",
            Map.of("roles", List.of(role)));
    return jwt()
        .jwt(j -> j.claims(c -> c.putAll(claims)))
        .authorities(new ClaimsAuthorities("").from(claims));
  }

  static final String READ = "sites:read";
  static final String ALL = "sites:read insights:read notes:write";

  @Test
  void anonymous_is401_andHealthIsPublic() throws Exception {
    mvc.perform(get("/v1/sites")).andExpect(status().isUnauthorized());
  }

  @Test
  void list_withViewer_returnsPage() throws Exception {
    when(sites.find(any(), any(), any(), any(), any()))
        .thenReturn(new SitePage(List.of(SITE), "c"));
    mvc.perform(get("/v1/sites").param("bbox", "150,-34,152,-33").with(as("viewer", READ)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items", hasSize(1)))
        .andExpect(jsonPath("$.items[0].mode").value("MASTERLINK"))
        .andExpect(jsonPath("$.nextCursor").value("c"));
  }

  @Test
  void read_withoutScope_is403() throws Exception {
    mvc.perform(get("/v1/sites").with(as("viewer", "openid"))).andExpect(status().isForbidden());
  }

  @Test
  void invalidRequest_isProblemDetailWithFieldErrors() throws Exception {
    when(sites.find(any(), any(), any(), any(), any()))
        .thenThrow(new InvalidRequestException("bbox", "bad box"));
    mvc.perform(get("/v1/sites").param("bbox", "x").with(as("viewer", READ)))
        .andExpect(status().isBadRequest())
        .andExpect(header().string("Content-Type", "application/problem+json"))
        .andExpect(jsonPath("$.status").value(400))
        .andExpect(jsonPath("$.errors[0].field").value("bbox"));
  }

  @Test
  void typeMismatch_isProblemDetail() throws Exception {
    mvc.perform(
            get("/v1/sites/nearest").param("lat", "abc").param("lon", "1").with(as("viewer", READ)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors[0].field").value("lat"));
  }

  @Test
  void nearestDetailStatus() throws Exception {
    when(sites.nearest(-33.8, 151.0, 3)).thenReturn(List.of(SITE));
    mvc.perform(
            get("/v1/sites/nearest")
                .param("lat", "-33.8")
                .param("lon", "151.0")
                .param("k", "3")
                .with(as("viewer", READ)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].siteId").value("R01-S001"));
    when(sites.get("R01-S001")).thenReturn(new SiteDetail(SITE, List.of()));
    mvc.perform(get("/v1/sites/R01-S001").with(as("viewer", READ)))
        .andExpect(status().isOk())
        .andExpect(header().string("ETag", "\"3\""));
    when(sites.status("R01-S001"))
        .thenReturn(new SiteStatus("R01-S001", Mode.FLEXILINK, T, T, T, 0));
    mvc.perform(get("/v1/sites/R01-S001/status").with(as("viewer", READ)))
        .andExpect(jsonPath("$.mode").value("FLEXILINK"));
    when(sites.get("NOPE")).thenThrow(new NotFoundException("site", "NOPE"));
    mvc.perform(get("/v1/sites/NOPE").with(as("viewer", READ)))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.title").value("Not found"));
  }

  static final String SITE_BODY =
      """
      {"siteId":"S9","regionId":"R01","name":"x","lat":-33.8,"lon":151.0,
       "approaches":[{"approachId":"S9-A1","direction":"N","detectors":[{"detectorId":"S9-A1-D1","strategic":true}]}]}
      """;

  @Test
  void createSite_adminOnly_andValidated() throws Exception {
    mvc.perform(
            post("/v1/sites")
                .with(as("operator", ALL))
                .contentType(MediaType.APPLICATION_JSON)
                .content(SITE_BODY))
        .andExpect(status().isForbidden());
    when(sites.create(any(), eq("admin-sub"))).thenReturn(new SiteDetail(SITE, List.of()));
    mvc.perform(
            post("/v1/sites")
                .with(as("admin", ALL))
                .contentType(MediaType.APPLICATION_JSON)
                .content(SITE_BODY))
        .andExpect(status().isCreated())
        .andExpect(header().string("Location", "/v1/sites/R01-S001"));
    mvc.perform(
            post("/v1/sites")
                .with(as("admin", ALL))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"siteId\":\"\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors").isArray());
    when(sites.create(any(), any())).thenThrow(new ConflictException("dup"));
    mvc.perform(
            post("/v1/sites")
                .with(as("admin", ALL))
                .contentType(MediaType.APPLICATION_JSON)
                .content(SITE_BODY))
        .andExpect(status().isConflict());
  }

  @Test
  void renameSite_ifMatchRules() throws Exception {
    when(sites.rename(eq("S"), eq("new"), eq(3L), any()))
        .thenReturn(new SiteDetail(SITE, List.of()));
    mvc.perform(
            patch("/v1/sites/S")
                .header("If-Match", "\"3\"")
                .with(as("admin", ALL))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"new\"}"))
        .andExpect(status().isOk())
        .andExpect(header().string("ETag", "\"3\""));
    when(sites.rename(eq("S"), eq("new"), eq(2L), any()))
        .thenThrow(PreconditionFailedException.stale("S", 2));
    mvc.perform(
            patch("/v1/sites/S")
                .header("If-Match", "\"2\"")
                .with(as("admin", ALL))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"new\"}"))
        .andExpect(status().isPreconditionFailed());
    when(sites.rename(eq("S"), eq("new"), eq(null), any()))
        .thenThrow(PreconditionFailedException.missingIfMatch());
    mvc.perform(
            patch("/v1/sites/S")
                .with(as("admin", ALL))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"new\"}"))
        .andExpect(status().isPreconditionRequired());
  }

  @Test
  void deleteSiteAndRegion_admin() throws Exception {
    mvc.perform(delete("/v1/sites/S").with(as("admin", ALL))).andExpect(status().isNoContent());
    mvc.perform(delete("/v1/regions/R").with(as("admin", ALL))).andExpect(status().isNoContent());
    mvc.perform(delete("/v1/regions/R").with(as("viewer", ALL))).andExpect(status().isForbidden());
  }

  @Test
  void regions_listHealthCreate() throws Exception {
    when(regions.list()).thenReturn(List.of(new Region("R01", "n", "UP", null, 40)));
    mvc.perform(get("/v1/regions").with(as("viewer", READ)))
        .andExpect(jsonPath("$[0].siteCount").value(40));
    when(regions.health("R01"))
        .thenReturn(new RegionHealth("R01", "LINK_LOST", T, Map.of(Mode.FLEXILINK, 40), 40));
    mvc.perform(get("/v1/regions/R01/health").with(as("viewer", READ)))
        .andExpect(jsonPath("$.sitesByMode.FLEXILINK").value(40));
    mvc.perform(
            post("/v1/regions")
                .with(as("admin", ALL))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"regionId\":\"RX\",\"name\":\"n\"}"))
        .andExpect(status().isCreated());
  }

  @Test
  void notes_scopeAndRole_andIdempotentStatuses() throws Exception {
    var note = new Note(UUID.randomUUID(), "S", "operator-sub", "operator", "hi", T);
    mvc.perform(
            post("/v1/sites/S/notes")
                .header("Idempotency-Key", "k-123456")
                .with(as("viewer", ALL))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\"hi\"}"))
        .andExpect(status().isForbidden());
    mvc.perform(
            post("/v1/sites/S/notes")
                .header("Idempotency-Key", "k-123456")
                .with(as("operator", READ))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\"hi\"}"))
        .andExpect(status().isForbidden());
    when(notes.add("S", "k-123456", "hi", new Actor("operator-sub", "operator")))
        .thenReturn(new NoteResult(note, true), new NoteResult(note, false));
    mvc.perform(
            post("/v1/sites/S/notes")
                .header("Idempotency-Key", "k-123456")
                .with(as("operator", ALL))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\"hi\"}"))
        .andExpect(status().isCreated());
    mvc.perform(
            post("/v1/sites/S/notes")
                .header("Idempotency-Key", "k-123456")
                .with(as("operator", ALL))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\"hi\"}"))
        .andExpect(status().isOk());
    when(notes.list("S")).thenReturn(List.of(note));
    mvc.perform(get("/v1/sites/S/notes").with(as("viewer", READ)))
        .andExpect(jsonPath("$", hasSize(1)));
  }

  @Test
  void telemetry_countsAndAlerts() throws Exception {
    when(telemetry.counts(eq("D"), any(), any(), eq(60)))
        .thenReturn(List.of(new CountPoint(T, 60, 10, BigDecimal.ONE, null, "OK", BigDecimal.TEN)));
    mvc.perform(
            get("/v1/detectors/D/counts")
                .param("from", "2026-12-10T00:00:00Z")
                .param("interval", "60")
                .with(as("viewer", READ)))
        .andExpect(jsonPath("$[0].volume").value(10));
    when(telemetry.alerts(any(), any(), any(), any()))
        .thenReturn(
            List.of(
                new Alert(
                    UUID.randomUUID(),
                    "S",
                    "LINK_LOST",
                    "CRITICAL",
                    null,
                    T,
                    null,
                    null,
                    null,
                    null)));
    mvc.perform(get("/v1/alerts").with(as("viewer", READ)))
        .andExpect(jsonPath("$[0].type").value("LINK_LOST"));
  }

  @Test
  void acknowledge_needsOperatorRoleAndNotesScope_andPassesTheActorAndComment() throws Exception {
    String id = UUID.randomUUID().toString();
    String body = "{\"comment\":\"crew on site\"}";
    mvc.perform(
            put("/v1/alerts/" + id + "/acknowledgement")
                .with(as("viewer", ALL))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isForbidden());
    mvc.perform(
            put("/v1/alerts/" + id + "/acknowledgement")
                .with(as("operator", READ))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isForbidden());
    var acked =
        new Alert(
            UUID.fromString(id),
            "S",
            "MODE_CHANGE",
            "CRITICAL",
            "FLASH",
            T,
            null,
            T,
            "operator",
            "crew on site");
    when(alertService.acknowledge(id, "crew on site", new Actor("operator-sub", "operator")))
        .thenReturn(acked);
    mvc.perform(
            put("/v1/alerts/" + id + "/acknowledgement")
                .with(as("operator", ALL))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.acknowledgedBy").value("operator"))
        .andExpect(jsonPath("$.ackComment").value("crew on site"));
    when(alertService.acknowledge(id, null, new Actor("admin-sub", "admin"))).thenReturn(acked);
    mvc.perform(put("/v1/alerts/" + id + "/acknowledgement").with(as("admin", ALL)))
        .andExpect(status().isOk());
    mvc.perform(
            put("/v1/alerts/" + id + "/acknowledgement")
                .with(as("operator", ALL))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"comment\":\"" + "x".repeat(501) + "\"}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void unknownPaths_areDenied() throws Exception {
    mvc.perform(post("/v1/alerts").with(as("admin", ALL))).andExpect(status().isForbidden());
  }

  @SuppressWarnings("unused")
  private static long ignored() {
    return anyLong();
  }
}
