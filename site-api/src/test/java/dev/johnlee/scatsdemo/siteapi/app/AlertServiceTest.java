package dev.johnlee.scatsdemo.siteapi.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.johnlee.scatsdemo.siteapi.domain.InvalidRequestException;
import dev.johnlee.scatsdemo.siteapi.domain.Models.Actor;
import dev.johnlee.scatsdemo.siteapi.domain.Models.Alert;
import dev.johnlee.scatsdemo.siteapi.domain.NotFoundException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Alert acknowledgement: first one wins and is audited; replays write nothing; validation. */
class AlertServiceTest {

  static final Instant T = Instant.parse("2026-12-11T03:00:00Z");
  static final Actor OP = new Actor("op-sub", "operator");
  static final UUID ID = UUID.fromString("7d1f8f2e-2b7a-4a43-9d5e-0b1c2d3e4f50");

  final TelemetryRepository telemetry = mock(TelemetryRepository.class);
  final AuditLog audit = mock(AuditLog.class);
  final AlertService service = new AlertService(telemetry, audit, Clock.fixed(T, ZoneOffset.UTC));

  static Alert acked(String comment) {
    return new Alert(
        ID, "R01-S001", "MODE_CHANGE", "CRITICAL", "FLASH", T, null, T, "operator", comment);
  }

  @Test
  void acknowledge_firstTime_recordsActorTimeAndCommentAndAudits() {
    when(telemetry.acknowledge(ID, "crew on site", OP, T)).thenReturn(true);
    when(telemetry.alert(ID)).thenReturn(Optional.of(acked("crew on site")));
    Alert result = service.acknowledge(ID.toString(), "  crew on site ", OP);
    assertThat(result.acknowledgedBy()).isEqualTo("operator");
    verify(audit)
        .record(
            "op-sub",
            "alert.acknowledge",
            "alert:" + ID,
            Map.of("siteId", "R01-S001", "type", "MODE_CHANGE", "comment", "crew on site"));
  }

  @Test
  void acknowledge_alreadyAcknowledged_returnsOriginalWithoutAudit() {
    when(telemetry.acknowledge(eq(ID), any(), any(), any())).thenReturn(false);
    when(telemetry.alert(ID)).thenReturn(Optional.of(acked("first")));
    assertThat(service.acknowledge(ID.toString(), "second", OP).ackComment()).isEqualTo("first");
    verify(audit, never()).record(anyString(), anyString(), anyString(), any());
  }

  @Test
  void acknowledge_blankComment_isStoredAsNull_andAuditOmitsIt() {
    when(telemetry.acknowledge(ID, null, OP, T)).thenReturn(true);
    when(telemetry.alert(ID)).thenReturn(Optional.of(acked(null)));
    service.acknowledge(ID.toString(), "   ", OP);
    verify(audit)
        .record(
            "op-sub",
            "alert.acknowledge",
            "alert:" + ID,
            Map.of("siteId", "R01-S001", "type", "MODE_CHANGE"));
  }

  @Test
  void acknowledge_unknownAlert_is404() {
    when(telemetry.alert(ID)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.acknowledge(ID.toString(), null, OP))
        .isInstanceOf(NotFoundException.class);
  }

  @Test
  void acknowledge_invalidIdOrTooLongComment_is400() {
    assertThatThrownBy(() -> service.acknowledge("not-a-uuid", null, OP))
        .isInstanceOf(InvalidRequestException.class);
    assertThatThrownBy(() -> service.acknowledge(null, null, OP))
        .isInstanceOf(InvalidRequestException.class);
    assertThatThrownBy(() -> service.acknowledge(ID.toString(), "x".repeat(501), OP))
        .isInstanceOf(InvalidRequestException.class);
  }
}
