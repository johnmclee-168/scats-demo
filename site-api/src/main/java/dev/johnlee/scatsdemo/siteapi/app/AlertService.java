package dev.johnlee.scatsdemo.siteapi.app;

import dev.johnlee.scatsdemo.siteapi.domain.Acknowledgement;
import dev.johnlee.scatsdemo.siteapi.domain.Models.Actor;
import dev.johnlee.scatsdemo.siteapi.domain.Models.Alert;
import dev.johnlee.scatsdemo.siteapi.domain.NotFoundException;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Operator acknowledgement of alerts. Idempotent: the first acknowledgement wins and is audited;
 * repeating it (same or another operator) returns the alert with the original acknowledgement and
 * writes nothing. Acknowledging does not close an alert.
 */
@Service
public class AlertService {

  private final TelemetryRepository telemetry;
  private final AuditLog audit;
  private final Clock clock;

  public AlertService(TelemetryRepository telemetry, AuditLog audit, Clock clock) {
    this.telemetry = telemetry;
    this.audit = audit;
    this.clock = clock;
  }

  @Transactional
  public Alert acknowledge(String alertId, String comment, Actor actor) {
    UUID id = Acknowledgement.alertId(alertId);
    String text = Acknowledgement.comment(comment);
    boolean first = telemetry.acknowledge(id, text, actor, clock.instant());
    Alert alert =
        telemetry.alert(id).orElseThrow(() -> new NotFoundException("alert", id.toString()));
    if (first) {
      Map<String, Object> detail = new LinkedHashMap<>();
      detail.put("siteId", alert.siteId());
      detail.put("type", alert.type());
      if (text != null) {
        detail.put("comment", text);
      }
      audit.record(actor.sub(), "alert.acknowledge", "alert:" + id, detail);
    }
    return alert;
  }
}
