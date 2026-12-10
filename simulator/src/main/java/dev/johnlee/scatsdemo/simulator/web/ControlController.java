package dev.johnlee.scatsdemo.simulator.web;

import dev.johnlee.scatsdemo.simulator.app.SimulatorEngine;
import dev.johnlee.scatsdemo.simulator.domain.Chaos;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Drill controls for the simulator (internal network only; on the AWS gateway the port is not
 * exposed). When CONTROL_TOKEN is set, every call must send it in {@code X-Control-Token}.
 */
@RestController
@RequestMapping("/control")
public class ControlController {

  private final SimulatorEngine engine;
  private final Chaos chaos;
  private final Clock clock;
  private final String token;

  public ControlController(
      SimulatorEngine engine,
      Chaos chaos,
      Clock clock,
      @Value("${app.control.token:}") String token) {
    this.engine = engine;
    this.chaos = chaos;
    this.clock = clock;
    this.token = token;
  }

  private void authorise(String provided) {
    if (!token.isEmpty() && !token.equals(provided)) {
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "X-Control-Token required");
    }
  }

  @GetMapping("/state")
  public Map<String, Object> state(
      @RequestHeader(value = "X-Control-Token", required = false) String t) {
    authorise(t);
    return chaos.describe(clock.instant());
  }

  @PostMapping("/link-loss")
  public Map<String, Object> linkLoss(
      @RequestParam String regionId,
      @RequestParam(defaultValue = "60") int seconds,
      @RequestHeader(value = "X-Control-Token", required = false) String t) {
    authorise(t);
    requireRegion(regionId);
    if (seconds < 5 || seconds > 3600) {
      throw new IllegalArgumentException("seconds must be between 5 and 3600");
    }
    chaos.loseLink(regionId, clock.instant().plusSeconds(seconds));
    return Map.of("regionId", regionId, "linkLostForSeconds", seconds);
  }

  @PostMapping("/link-restore")
  public Map<String, Object> linkRestore(
      @RequestParam String regionId,
      @RequestHeader(value = "X-Control-Token", required = false) String t) {
    authorise(t);
    requireRegion(regionId);
    return Map.of("regionId", regionId, "releasedEvents", engine.restoreLink(regionId));
  }

  @PostMapping("/detector-fault")
  public Map<String, Object> detectorFault(
      @RequestParam String detectorId,
      @RequestParam String kind,
      @RequestParam(defaultValue = "15") int minutes,
      @RequestHeader(value = "X-Control-Token", required = false) String t) {
    authorise(t);
    if (!engine.hasDetector(detectorId)) {
      throw new IllegalArgumentException("unknown detector " + detectorId);
    }
    var until = clock.instant().plus(Duration.ofMinutes(Math.clamp(minutes, 1, 240)));
    switch (kind) {
      case "STUCK" -> chaos.stick(detectorId, until);
      case "DEAD" -> chaos.kill(detectorId, until);
      default -> throw new IllegalArgumentException("kind must be STUCK or DEAD");
    }
    return Map.of("detectorId", detectorId, "kind", kind, "until", until.toString());
  }

  @PostMapping("/chaos")
  public Map<String, Object> rates(
      @RequestParam(defaultValue = "0") double duplicatePct,
      @RequestParam(defaultValue = "0") double delayPct,
      @RequestHeader(value = "X-Control-Token", required = false) String t) {
    authorise(t);
    chaos.setDuplicatePct(duplicatePct);
    chaos.setDelayPct(delayPct);
    return chaos.describe(clock.instant());
  }

  @PostMapping("/daily-files")
  public Map<String, Object> dailyFiles(
      @RequestParam LocalDate date,
      @RequestHeader(value = "X-Control-Token", required = false) String t) {
    authorise(t);
    List<String> written = engine.writeDailyFiles(date);
    return Map.of("date", date.toString(), "files", written);
  }

  private void requireRegion(String regionId) {
    if (!engine.regions().contains(regionId)) {
      throw new IllegalArgumentException("unknown region " + regionId);
    }
  }

  @ExceptionHandler(IllegalArgumentException.class)
  ResponseEntity<Map<String, String>> badRequest(IllegalArgumentException e) {
    return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
  }
}
