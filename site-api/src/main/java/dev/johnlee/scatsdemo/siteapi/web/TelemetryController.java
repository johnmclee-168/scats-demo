package dev.johnlee.scatsdemo.siteapi.web;

import dev.johnlee.scatsdemo.siteapi.app.TelemetryService;
import dev.johnlee.scatsdemo.siteapi.domain.Models.Alert;
import dev.johnlee.scatsdemo.siteapi.domain.Models.CountPoint;
import java.time.Instant;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Hot telemetry: detector counts (last 48 h, rolling average) and alerts. */
@RestController
public class TelemetryController {

  private final TelemetryService telemetry;

  public TelemetryController(TelemetryService telemetry) {
    this.telemetry = telemetry;
  }

  @GetMapping("/v1/detectors/{detectorId}/counts")
  public List<CountPoint> counts(
      @PathVariable String detectorId,
      @RequestParam(required = false) Instant from,
      @RequestParam(required = false) Instant to,
      @RequestParam(required = false) Integer interval) {
    return telemetry.counts(detectorId, from, to, interval);
  }

  @GetMapping("/v1/alerts")
  public List<Alert> alerts(
      @RequestParam(required = false) String state,
      @RequestParam(required = false) String siteId,
      @RequestParam(required = false) String regionId,
      @RequestParam(required = false) Integer limit) {
    return telemetry.alerts(state, siteId, regionId, limit);
  }
}
