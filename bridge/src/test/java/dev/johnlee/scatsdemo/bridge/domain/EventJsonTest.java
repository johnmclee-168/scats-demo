package dev.johnlee.scatsdemo.bridge.domain;

import static org.assertj.core.api.Assertions.assertThat;

import dev.johnlee.scatsdemo.events.ControllerEvent;
import dev.johnlee.scatsdemo.events.CycleReport;
import dev.johnlee.scatsdemo.events.DetectorCount;
import dev.johnlee.scatsdemo.events.Heartbeat;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/**
 * Raw JSON contract with the Glue job: eventType, ISO timestamps, type fields, newline-terminated.
 */
class EventJsonTest {

  static final Instant T = Instant.parse("2026-12-10T09:00:00Z");

  @Test
  void detectorCount_isFlatJsonLineKeyedBySite() {
    var r =
        EventJson.toRecord(
            new DetectorCount("e1", "R01-S001", "R01", T, T, "D1", T, 60, 12, 20.5, null));
    String json = new String(r.data(), StandardCharsets.UTF_8);
    assertThat(r.partitionKey()).isEqualTo("R01-S001");
    assertThat(json).endsWith("\n");
    assertThat(json)
        .contains(
            "\"eventType\":\"DetectorCount\"",
            "\"intervalStart\":\"2026-12-10T09:00:00Z\"",
            "\"volume\":12");
  }

  @Test
  void otherTypes_carryTheirFields() {
    assertThat(EventJson.toMap(new CycleReport("c", "S", "R", T, T, 90, 0.4)))
        .containsEntry("greenRatio", 0.4);
    assertThat(
            EventJson.toMap(
                new ControllerEvent("x", "S", "R", T, T, "MODE_CHANGE", "A", "B", null)))
        .containsEntry("type", "MODE_CHANGE")
        .containsEntry("modeAfter", "B");
    assertThat(EventJson.toMap(new Heartbeat("h", "S", "R", T, T, 5)))
        .containsEntry("sequence", 5L)
        .containsEntry("eventType", "Heartbeat");
  }
}
