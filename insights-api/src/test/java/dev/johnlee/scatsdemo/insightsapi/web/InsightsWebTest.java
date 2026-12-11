package dev.johnlee.scatsdemo.insightsapi.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.johnlee.scatsdemo.insightsapi.app.InsightsService;
import dev.johnlee.scatsdemo.insightsapi.config.SecurityConfig;
import dev.johnlee.scatsdemo.insightsapi.domain.InvalidRequestException;
import dev.johnlee.scatsdemo.insightsapi.domain.QueryExecution;
import dev.johnlee.scatsdemo.insightsapi.domain.QueryNotFoundException;
import dev.johnlee.scatsdemo.insightsapi.domain.QueryTemplate;
import dev.johnlee.scatsdemo.insightsapi.domain.UnsupportedTemplateException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** HTTP contract: scope insights:read, 202 + Location, polling, and problem details. */
@WebMvcTest(InsightsController.class)
@Import(SecurityConfig.class)
class InsightsWebTest {

  @Autowired MockMvc mvc;
  @MockitoBean InsightsService insights;
  @MockitoBean JwtDecoder jwtDecoder;

  static JwtRequestPostProcessor as(String scopes) {
    Map<String, Object> claims =
        Map.of("sub", "u", "scope", scopes, "realm_access", Map.of("roles", List.of("viewer")));
    return jwt()
        .jwt(j -> j.claims(c -> c.putAll(claims)))
        .authorities(new ClaimsAuthorities("").from(claims));
  }

  @Test
  void requiresTokenAndScope() throws Exception {
    mvc.perform(get("/v1/insights/templates")).andExpect(status().isUnauthorized());
    mvc.perform(get("/v1/insights/templates").with(as("sites:read")))
        .andExpect(status().isForbidden());
    when(insights.engineName()).thenReturn("postgres");
    mvc.perform(get("/v1/insights/templates").with(as("insights:read")))
        .andExpect(jsonPath("$.engine").value("postgres"))
        .andExpect(jsonPath("$.templates.length()").value(QueryTemplate.values().length));
  }

  @Test
  void startAndPoll() throws Exception {
    when(insights.start(eq("T1"), any()))
        .thenReturn(QueryExecution.pending("query-0001", QueryExecution.QUEUED));
    mvc.perform(
            post("/v1/insights/queries")
                .with(as("insights:read"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"template\":\"T1\",\"params\":{\"from\":\"2026-12-01\",\"to\":\"2026-12-02\"}}"))
        .andExpect(status().isAccepted())
        .andExpect(header().string("Location", "/v1/insights/queries/query-0001"));
    when(insights.get("query-0001"))
        .thenReturn(
            new QueryExecution(
                "query-0001",
                QueryExecution.SUCCEEDED,
                null,
                List.of("site_id"),
                List.of(List.of("R01-S001")),
                0L));
    mvc.perform(get("/v1/insights/queries/query-0001").with(as("insights:read")))
        .andExpect(jsonPath("$.rows[0][0]").value("R01-S001"));
  }

  @Test
  void errorsAreProblemDetails() throws Exception {
    when(insights.start(eq("T9"), any()))
        .thenThrow(new InvalidRequestException("template", "must be one of T1, T2, T3, T4"));
    mvc.perform(
            post("/v1/insights/queries")
                .with(as("insights:read"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"template\":\"T9\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors[0].field").value("template"));
    when(insights.start(eq("T3"), any()))
        .thenThrow(new UnsupportedTemplateException(QueryTemplate.T3, "postgres"));
    mvc.perform(
            post("/v1/insights/queries")
                .with(as("insights:read"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"template\":\"T3\"}"))
        .andExpect(status().isUnprocessableEntity());
    when(insights.get("query-9999")).thenThrow(new QueryNotFoundException("query-9999"));
    mvc.perform(get("/v1/insights/queries/query-9999").with(as("insights:read")))
        .andExpect(status().isNotFound());
  }
}
