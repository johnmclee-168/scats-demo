package dev.johnlee.scatsdemo.simulator.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.johnlee.scatsdemo.simulator.app.SimulatorEngine;
import dev.johnlee.scatsdemo.simulator.domain.Chaos;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Drill control API: token check, validation, link loss, detector faults, chaos rates, files. */
@WebMvcTest(ControlController.class)
@Import(ControlControllerTest.Beans.class)
@TestPropertySource(properties = "app.control.token=secret-token")
class ControlControllerTest {

  @TestConfiguration
  static class Beans {
    @Bean
    Chaos chaos() {
      return new Chaos();
    }

    @Bean
    Clock clock() {
      return Clock.fixed(Instant.parse("2026-12-10T00:00:00Z"), ZoneOffset.UTC);
    }
  }

  @Autowired MockMvc mvc;
  @MockitoBean SimulatorEngine engine;

  @Test
  void requiresTheControlToken() throws Exception {
    mvc.perform(get("/control/state")).andExpect(status().isUnauthorized());
    mvc.perform(get("/control/state").header("X-Control-Token", "secret-token"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.duplicatePct").value(0.0));
  }

  @Test
  void linkLossAndRestore() throws Exception {
    when(engine.regions()).thenReturn(Set.of("R02"));
    when(engine.restoreLink("R02")).thenReturn(12);
    mvc.perform(
            post("/control/link-loss")
                .param("regionId", "R02")
                .param("seconds", "60")
                .header("X-Control-Token", "secret-token"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.linkLostForSeconds").value(60));
    mvc.perform(
            post("/control/link-restore")
                .param("regionId", "R02")
                .header("X-Control-Token", "secret-token"))
        .andExpect(jsonPath("$.releasedEvents").value(12));
    mvc.perform(
            post("/control/link-loss")
                .param("regionId", "R09")
                .header("X-Control-Token", "secret-token"))
        .andExpect(status().isBadRequest());
    mvc.perform(
            post("/control/link-loss")
                .param("regionId", "R02")
                .param("seconds", "1")
                .header("X-Control-Token", "secret-token"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void detectorFaultsChaosAndFiles() throws Exception {
    when(engine.hasDetector("D1")).thenReturn(true);
    when(engine.writeDailyFiles(any())).thenReturn(List.of("f1"));
    mvc.perform(
            post("/control/detector-fault")
                .param("detectorId", "D1")
                .param("kind", "STUCK")
                .header("X-Control-Token", "secret-token"))
        .andExpect(status().isOk());
    mvc.perform(
            post("/control/detector-fault")
                .param("detectorId", "D1")
                .param("kind", "DEAD")
                .header("X-Control-Token", "secret-token"))
        .andExpect(status().isOk());
    mvc.perform(
            post("/control/detector-fault")
                .param("detectorId", "D1")
                .param("kind", "ODD")
                .header("X-Control-Token", "secret-token"))
        .andExpect(status().isBadRequest());
    mvc.perform(
            post("/control/detector-fault")
                .param("detectorId", "X")
                .param("kind", "DEAD")
                .header("X-Control-Token", "secret-token"))
        .andExpect(status().isBadRequest());
    mvc.perform(
            post("/control/chaos")
                .param("duplicatePct", "1")
                .param("delayPct", "1")
                .header("X-Control-Token", "secret-token"))
        .andExpect(jsonPath("$.delayPct").value(1.0));
    mvc.perform(
            post("/control/daily-files")
                .param("date", "2026-12-10")
                .header("X-Control-Token", "secret-token"))
        .andExpect(jsonPath("$.files[0]").value("f1"));
  }
}
