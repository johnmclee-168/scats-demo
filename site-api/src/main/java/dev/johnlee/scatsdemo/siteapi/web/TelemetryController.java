package dev.johnlee.scatsdemo.siteapi.web;

import dev.johnlee.scatsdemo.siteapi.app.AlertService;
import dev.johnlee.scatsdemo.siteapi.app.TelemetryService;
import dev.johnlee.scatsdemo.siteapi.domain.Models.Alert;
import dev.johnlee.scatsdemo.siteapi.domain.Models.CountPoint;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Hot telemetry: detector counts (last 48 h, rolling average) and alerts, plus the operator's
 * acknowledgement of an alert (idempotent PUT; role operator and scope notes:write).
 */
@RestController
public class TelemetryController {

  private final TelemetryService telemetry;
  private final AlertService alerts;

  public TelemetryController(TelemetryService telemetry, AlertService alerts) {
    this.telemetry = telemetry;
    this.alerts = alerts;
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

  @PutMapping("/v1/alerts/{alertId}/acknowledgement")
  public Alert acknowledge(
      @PathVariable String alertId,
      @Valid @RequestBody(required = false) Requests.Acknowledge body,
      @AuthenticationPrincipal Jwt jwt) {
    return alerts.acknowledge(alertId, body == null ? null : body.comment(), Actors.from(jwt));
  }
}
