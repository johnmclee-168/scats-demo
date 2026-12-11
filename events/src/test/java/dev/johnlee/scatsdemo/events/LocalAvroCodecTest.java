package dev.johnlee.scatsdemo.events;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

/** Round trips, schema evolution (v1 -> v2) and malformed input for the local Avro codec. */
class LocalAvroCodecTest {

  private static final Instant T = Instant.parse("2026-12-10T09:00:00Z");
  private final LocalAvroCodec codec = new LocalAvroCodec();

  @Test
  void encodeDecode_detectorCountV2_roundTrips() {
    var event =
        new DetectorCount(
            "e1", "R01-S001", "R01", T, T.plusMillis(5), "R01-S001-A1-D1", T, 60, 17, 23.5, "OK");
    assertThat(codec.decode(EventType.DETECTOR_COUNT, codec.encode(event))).isEqualTo(event);
  }

  @Test
  void decode_v1DetectorCount_readsWithV2SchemaAndNullQualityFlag() {
    var event =
        new DetectorCount("e2", "R01-S001", "R01", T, T, "R01-S001-A1-D1", T, 60, 5, 1.0, "OK");
    byte[] v1 = codec.encode(event, 1);
    var decoded = (DetectorCount) codec.decode(EventType.DETECTOR_COUNT, v1);
    assertThat(decoded.qualityFlag()).isNull();
    assertThat(decoded.volume()).isEqualTo(5);
  }

  @Test
  void encodeDecode_allOtherTypes_roundTrip() {
    TrafficEvent[] events = {
      new CycleReport("c", "R01-S002", "R01", T, T, 90, 0.45),
      new ControllerEvent(
          "x", "R01-S002", "R01", T, T, "MODE_CHANGE", "MASTERLINK", "ISOLATED", null),
      new Heartbeat("h", "R01-S002", "R01", T, T, 42L)
    };
    for (TrafficEvent e : events) {
      assertThat(codec.decode(e.type(), codec.encode(e))).isEqualTo(e);
    }
  }

  @Test
  void decode_missingHeader_throwsInvalidEvent() {
    assertThatThrownBy(() -> codec.decode(EventType.HEARTBEAT, new byte[] {1, 2}))
        .isInstanceOf(InvalidEventException.class);
    assertThatThrownBy(() -> codec.decode(EventType.HEARTBEAT, null))
        .isInstanceOf(InvalidEventException.class);
  }

  @Test
  void decode_unknownVersion_throwsInvalidEvent() {
    byte[] bytes = codec.encode(new Heartbeat("h", "s", "r", T, T, 1L));
    bytes[4] = 9;
    assertThatThrownBy(() -> codec.decode(EventType.HEARTBEAT, bytes))
        .isInstanceOf(InvalidEventException.class)
        .hasMessageContaining("version 9");
  }

  @Test
  void decode_truncatedBody_throwsInvalidEvent() {
    byte[] bytes = codec.encode(new Heartbeat("h", "s", "r", T, T, 1L));
    byte[] truncated = Arrays.copyOf(bytes, 7);
    assertThatThrownBy(() -> codec.decode(EventType.HEARTBEAT, truncated))
        .isInstanceOf(InvalidEventException.class);
  }

  @Test
  void serde_resolvesTypeFromTopic() {
    var serde = new TrafficEventSerde();
    var hb = new Heartbeat("h", "R02-S001", "R02", T, T, 7L);
    byte[] bytes = serde.serializer().serialize(EventType.HEARTBEAT.topic(), hb);
    assertThat(serde.deserializer().deserialize(EventType.HEARTBEAT.topic(), bytes)).isEqualTo(hb);
    assertThat(serde.serializer().serialize("t", null)).isNull();
    assertThat(serde.deserializer().deserialize(EventType.HEARTBEAT.topic(), null)).isNull();
  }
}
