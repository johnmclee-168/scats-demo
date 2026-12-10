package dev.johnlee.scatsdemo.bridge.domain;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.johnlee.scatsdemo.events.ControllerEvent;
import dev.johnlee.scatsdemo.events.CycleReport;
import dev.johnlee.scatsdemo.events.DetectorCount;
import dev.johnlee.scatsdemo.events.Heartbeat;
import dev.johnlee.scatsdemo.events.TrafficEvent;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Converts events to the lake's raw JSON shape: a flat object with {@code eventType}, ISO-8601 UTC
 * timestamps and the type's fields. This is the contract with the Glue job (glue/scats_glue).
 */
public final class EventJson {

  private static final ObjectMapper JSON = new ObjectMapper();

  private EventJson() {}

  public static Map<String, Object> toMap(TrafficEvent e) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("eventType", e.type().schemaName());
    m.put("eventId", e.eventId());
    m.put("siteId", e.siteId());
    m.put("regionId", e.regionId());
    m.put("eventTime", e.eventTime().toString());
    m.put("producedAt", e.producedAt().toString());
    switch (e) {
      case DetectorCount d -> {
        m.put("detectorId", d.detectorId());
        m.put("intervalStart", d.intervalStart().toString());
        m.put("intervalSeconds", d.intervalSeconds());
        m.put("volume", d.volume());
        m.put("occupancyPct", d.occupancyPct());
        m.put("qualityFlag", d.qualityFlag());
      }
      case CycleReport c -> {
        m.put("cycleSeconds", c.cycleSeconds());
        m.put("greenRatio", c.greenRatio());
      }
      case ControllerEvent c -> {
        m.put("type", c.kind());
        m.put("modeBefore", c.modeBefore());
        m.put("modeAfter", c.modeAfter());
        m.put("detail", c.detail());
      }
      case Heartbeat h -> m.put("sequence", h.sequence());
    }
    return m;
  }

  public static KinesisRecord toRecord(TrafficEvent e) {
    try {
      byte[] json = (JSON.writeValueAsString(toMap(e)) + "\n").getBytes(StandardCharsets.UTF_8);
      return new KinesisRecord(e.siteId(), json);
    } catch (JsonProcessingException ex) {
      throw new IllegalStateException("cannot serialise event " + e.eventId(), ex);
    }
  }
}
