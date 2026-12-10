package dev.johnlee.scatsdemo.events;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.time.Instant;
import org.apache.avro.Schema;
import org.apache.avro.generic.GenericData;
import org.apache.avro.generic.GenericDatumReader;
import org.apache.avro.generic.GenericDatumWriter;
import org.apache.avro.generic.GenericRecord;
import org.apache.avro.io.BinaryEncoder;
import org.apache.avro.io.DecoderFactory;
import org.apache.avro.io.EncoderFactory;

/**
 * Avro codec for {@code SERDE_MODE=local}: no schema registry. The wire format is a magic byte
 * {@code 0x00}, a 4-byte big-endian writer schema version, then the Avro binary body. Readers
 * resolve the writer's version against the latest schema, so v1 data is readable by v2 consumers
 * (backward compatibility). The e2e tests write the same format.
 */
public final class LocalAvroCodec {

  static final byte MAGIC = 0x00;
  private static final int HEADER_BYTES = 5;

  /** Encodes an event with the latest schema version for its type. */
  public byte[] encode(TrafficEvent event) {
    return encode(event, event.type().latestVersion());
  }

  /** Encodes an event with a specific schema version (used to test schema evolution). */
  public byte[] encode(TrafficEvent event, int version) {
    Schema schema = SchemaCatalog.schema(event.type(), version);
    GenericRecord record = AvroMapping.toRecord(event, schema, version);
    try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      out.write(MAGIC);
      out.write(ByteBuffer.allocate(4).putInt(version).array());
      BinaryEncoder encoder = EncoderFactory.get().binaryEncoder(out, null);
      new GenericDatumWriter<GenericRecord>(schema).write(record, encoder);
      encoder.flush();
      return out.toByteArray();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** Decodes bytes written by {@link #encode} for the given event type. */
  public TrafficEvent decode(EventType type, byte[] bytes) {
    if (bytes == null || bytes.length < HEADER_BYTES || bytes[0] != MAGIC) {
      throw new InvalidEventException("Missing or invalid local Avro header for " + type);
    }
    int writerVersion = ByteBuffer.wrap(bytes, 1, 4).getInt();
    if (writerVersion < 1 || writerVersion > type.latestVersion()) {
      throw new InvalidEventException("Unknown schema version " + writerVersion + " for " + type);
    }
    Schema writer = SchemaCatalog.schema(type, writerVersion);
    Schema reader = SchemaCatalog.latest(type);
    try {
      GenericRecord record =
          new GenericDatumReader<GenericRecord>(writer, reader, GenericData.get())
              .read(
                  null,
                  DecoderFactory.get()
                      .binaryDecoder(bytes, HEADER_BYTES, bytes.length - HEADER_BYTES, null));
      return AvroMapping.fromRecord(type, record);
    } catch (IOException | RuntimeException e) {
      throw new InvalidEventException("Cannot decode " + type + ": " + e.getMessage(), e);
    }
  }

  /** Mapping between event records and Avro generic records. */
  static final class AvroMapping {
    private AvroMapping() {}

    static GenericRecord toRecord(TrafficEvent e, Schema schema, int version) {
      GenericRecord r = new GenericData.Record(schema);
      r.put("eventId", e.eventId());
      r.put("siteId", e.siteId());
      r.put("regionId", e.regionId());
      r.put("eventTime", e.eventTime().toEpochMilli());
      r.put("producedAt", e.producedAt().toEpochMilli());
      r.put("schemaVersion", version);
      switch (e) {
        case DetectorCount d -> {
          r.put("detectorId", d.detectorId());
          r.put("intervalStart", d.intervalStart().toEpochMilli());
          r.put("intervalSeconds", d.intervalSeconds());
          r.put("volume", d.volume());
          r.put("occupancyPct", d.occupancyPct());
          if (schema.getField("qualityFlag") != null) {
            r.put("qualityFlag", d.qualityFlag());
          }
        }
        case CycleReport c -> {
          r.put("cycleSeconds", c.cycleSeconds());
          r.put("greenRatio", c.greenRatio());
        }
        case ControllerEvent c -> {
          r.put("type", c.kind());
          r.put("modeBefore", c.modeBefore());
          r.put("modeAfter", c.modeAfter());
          r.put("detail", c.detail());
        }
        case Heartbeat h -> r.put("sequence", h.sequence());
      }
      return r;
    }

    static TrafficEvent fromRecord(EventType type, GenericRecord r) {
      String eventId = str(r, "eventId");
      String siteId = str(r, "siteId");
      String regionId = str(r, "regionId");
      Instant eventTime = Instant.ofEpochMilli((Long) r.get("eventTime"));
      Instant producedAt = Instant.ofEpochMilli((Long) r.get("producedAt"));
      return switch (type) {
        case DETECTOR_COUNT ->
            new DetectorCount(
                eventId,
                siteId,
                regionId,
                eventTime,
                producedAt,
                str(r, "detectorId"),
                Instant.ofEpochMilli((Long) r.get("intervalStart")),
                (Integer) r.get("intervalSeconds"),
                (Integer) r.get("volume"),
                (Double) r.get("occupancyPct"),
                str(r, "qualityFlag"));
        case CYCLE_REPORT ->
            new CycleReport(
                eventId,
                siteId,
                regionId,
                eventTime,
                producedAt,
                (Integer) r.get("cycleSeconds"),
                (Double) r.get("greenRatio"));
        case CONTROLLER_EVENT ->
            new ControllerEvent(
                eventId,
                siteId,
                regionId,
                eventTime,
                producedAt,
                str(r, "type"),
                str(r, "modeBefore"),
                str(r, "modeAfter"),
                str(r, "detail"));
        case HEARTBEAT ->
            new Heartbeat(
                eventId, siteId, regionId, eventTime, producedAt, (Long) r.get("sequence"));
      };
    }

    private static String str(GenericRecord r, String field) {
      if (r.getSchema().getField(field) == null) {
        return null;
      }
      Object v = r.get(field);
      return v == null ? null : v.toString();
    }
  }
}
