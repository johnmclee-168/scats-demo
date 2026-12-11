package dev.johnlee.scatsdemo.siteapi.web;

import static org.assertj.core.api.Assertions.assertThat;

import dev.johnlee.scatsdemo.siteapi.app.AlertService;
import dev.johnlee.scatsdemo.siteapi.app.NoteService;
import dev.johnlee.scatsdemo.siteapi.app.RegionService;
import dev.johnlee.scatsdemo.siteapi.app.SiteService;
import dev.johnlee.scatsdemo.siteapi.app.TelemetryService;
import dev.johnlee.scatsdemo.siteapi.config.SecurityConfig;
import java.io.InputStream;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.yaml.snakeyaml.Yaml;

/**
 * Contract check (spec first): every operation in openapi.yaml is implemented, and every
 * implemented /v1 endpoint is documented. Runs on every PR in the unit-test job.
 */
@WebMvcTest
@Import(SecurityConfig.class)
class OpenApiContractTest {

  @Autowired
  @Qualifier("requestMappingHandlerMapping")
  RequestMappingHandlerMapping mappings;

  @MockitoBean SiteService sites;
  @MockitoBean RegionService regions;
  @MockitoBean TelemetryService telemetry;
  @MockitoBean NoteService notes;
  @MockitoBean AlertService alertService;
  @MockitoBean JwtDecoder jwtDecoder;

  @Test
  @SuppressWarnings("unchecked")
  void specAndControllersMatch() throws Exception {
    Set<String> documented = new TreeSet<>();
    try (InputStream in = getClass().getResourceAsStream("/static/openapi.yaml")) {
      Map<String, Object> spec = new Yaml().load(in);
      ((Map<String, Map<String, Object>>) spec.get("paths"))
          .forEach(
              (path, ops) ->
                  ops.keySet().forEach(m -> documented.add(m.toUpperCase() + " " + path)));
    }
    Set<String> implemented = new TreeSet<>();
    mappings
        .getHandlerMethods()
        .keySet()
        .forEach(
            info ->
                info.getPathPatternsCondition().getPatternValues().stream()
                    .filter(p -> p.startsWith("/v1"))
                    .forEach(
                        p ->
                            info.getMethodsCondition()
                                .getMethods()
                                .forEach(m -> implemented.add(m.name() + " " + p))));
    assertThat(implemented).isEqualTo(documented);
  }
}
