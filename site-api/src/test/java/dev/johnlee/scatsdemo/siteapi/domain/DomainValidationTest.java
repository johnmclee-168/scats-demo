package dev.johnlee.scatsdemo.siteapi.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import org.junit.jupiter.api.Test;

/** Validation rules of the Site API domain: bbox, points, paging, time ranges, notes, modes. */
class DomainValidationTest {

  @Test
  void boundingBox_parse_validBoxAndBlank() {
    var box = BoundingBox.parse(" 150.9,-33.95, 151.25,-33.75 ");
    assertThat(box.minLon()).isEqualTo(150.9);
    assertThat(box.maxLat()).isEqualTo(-33.75);
    assertThat(BoundingBox.parse(null)).isNull();
    assertThat(BoundingBox.parse(" ")).isNull();
  }

  @Test
  void boundingBox_parse_rejectsBadInput() {
    assertThatThrownBy(() -> BoundingBox.parse("1,2,3")).hasMessageContaining("expected minLon");
    assertThatThrownBy(() -> BoundingBox.parse("a,b,c,d")).hasMessageContaining("numbers");
    assertThatThrownBy(() -> BoundingBox.parse("151,-33,150,-34"))
        .hasMessageContaining("less than");
    assertThatThrownBy(() -> BoundingBox.parse("140,-40,150,-30")).hasMessageContaining("area");
    assertThatThrownBy(() -> BoundingBox.parse("190,-33,191,-32"))
        .hasMessageContaining("longitude");
    assertThatThrownBy(() -> BoundingBox.parse("150,-95,151,-33")).hasMessageContaining("latitude");
  }

  @Test
  void geoPoint_rejectsOutOfRangeAndNaN() {
    assertThat(new GeoPoint(-33.8, 151.2).lon()).isEqualTo(151.2);
    assertThatThrownBy(() -> new GeoPoint(Double.NaN, 0))
        .isInstanceOf(InvalidRequestException.class);
    assertThatThrownBy(() -> new GeoPoint(0, 181)).isInstanceOf(InvalidRequestException.class);
  }

  @Test
  void paging_limitAndCursorRoundTrip() {
    assertThat(Paging.limit(null)).isEqualTo(Paging.DEFAULT_LIMIT);
    assertThat(Paging.limit(7)).isEqualTo(7);
    assertThatThrownBy(() -> Paging.limit(0)).hasMessageContaining("limit");
    assertThatThrownBy(() -> Paging.limit(501)).hasMessageContaining("limit");
    assertThat(Paging.decode(Paging.encode("R01-S040"))).isEqualTo("R01-S040");
    assertThat(Paging.encode(null)).isNull();
    assertThat(Paging.decode("")).isNull();
    assertThatThrownBy(() -> Paging.decode("%%%")).hasMessageContaining("cursor");
  }

  @Test
  void timeRange_rules() {
    Instant t = Instant.parse("2026-12-10T00:00:00Z");
    assertThat(new TimeRange(t, t.plusSeconds(60)).to()).isEqualTo(t.plusSeconds(60));
    assertThatThrownBy(() -> new TimeRange(t, t)).hasMessageContaining("before");
    assertThatThrownBy(() -> new TimeRange(null, t)).hasMessageContaining("required");
    assertThatThrownBy(() -> new TimeRange(t, t.plusSeconds(49 * 3600)))
        .hasMessageContaining("48 hours");
    assertThat(TimeRange.interval(null)).isEqualTo(60);
    assertThat(TimeRange.interval(900)).isEqualTo(900);
    assertThatThrownBy(() -> TimeRange.interval(30)).hasMessageContaining("60 or 900");
  }

  @Test
  void noteText_andIdempotencyKey() {
    assertThat(NoteText.validate("  hello ")).isEqualTo("hello");
    assertThatThrownBy(() -> NoteText.validate("   ")).isInstanceOf(InvalidRequestException.class);
    assertThatThrownBy(() -> NoteText.validate(null)).isInstanceOf(InvalidRequestException.class);
    assertThatThrownBy(() -> NoteText.validate("x".repeat(2001)))
        .isInstanceOf(InvalidRequestException.class);
    assertThat(NoteText.idempotencyKey("abcdefgh")).isEqualTo("abcdefgh");
    assertThatThrownBy(() -> NoteText.idempotencyKey("short"))
        .hasMessageContaining("Idempotency-Key");
    assertThatThrownBy(() -> NoteText.idempotencyKey(null)).hasMessageContaining("Idempotency-Key");
  }

  @Test
  void mode_parseFilter() {
    assertThat(Mode.parseFilter(null)).isNull();
    assertThat(Mode.parseFilter(" ")).isNull();
    assertThat(Mode.parseFilter("flexilink")).isEqualTo(Mode.FLEXILINK);
    assertThatThrownBy(() -> Mode.parseFilter("ON")).hasMessageContaining("mode");
  }

  @Test
  void exceptions_carryFieldsAndMessages() {
    var invalid = new InvalidRequestException("bbox", "bad");
    assertThat(invalid.field()).isEqualTo("bbox");
    assertThat(invalid.reason()).isEqualTo("bad");
    assertThat(new NotFoundException("site", "X")).hasMessage("site 'X' not found");
    assertThat(new ConflictException("dup")).hasMessage("dup");
    assertThat(PreconditionFailedException.missingIfMatch().missing()).isTrue();
    assertThat(PreconditionFailedException.stale("S", 3).missing()).isFalse();
  }
}
