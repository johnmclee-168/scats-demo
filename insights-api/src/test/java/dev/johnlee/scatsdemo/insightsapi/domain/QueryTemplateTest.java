package dev.johnlee.scatsdemo.insightsapi.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Templates accept only their typed parameters: dates, bounded integers, region ids. */
class QueryTemplateTest {

  @Test
  void parse_knownAndUnknown() {
    assertThat(QueryTemplate.parse(" t1 ")).isEqualTo(QueryTemplate.T1);
    assertThatThrownBy(() -> QueryTemplate.parse("DROP TABLE"))
        .isInstanceOf(InvalidRequestException.class);
    assertThatThrownBy(() -> QueryTemplate.parse(null)).isInstanceOf(InvalidRequestException.class);
  }

  @Test
  void t1_validatesDatesRangeAndDefaults() {
    var q = QueryTemplate.T1.validate(Map.of("from", "2026-12-01", "to", "2026-12-10"));
    assertThat(q.params())
        .containsEntry("from", LocalDate.parse("2026-12-01"))
        .containsEntry("limit", 10)
        .containsEntry("regionId", null);
    assertThatThrownBy(
            () -> QueryTemplate.T1.validate(Map.of("from", "2026-12-10", "to", "2026-12-01")))
        .hasMessageContaining("before");
    assertThatThrownBy(
            () -> QueryTemplate.T1.validate(Map.of("from", "2026-10-01", "to", "2026-12-01")))
        .hasMessageContaining("31 days");
    assertThatThrownBy(() -> QueryTemplate.T1.validate(Map.of("from", "x", "to", "2026-12-01")))
        .hasMessageContaining("date");
    assertThatThrownBy(() -> QueryTemplate.T1.validate(Map.of("to", "2026-12-01")))
        .hasMessageContaining("required");
    assertThatThrownBy(
            () ->
                QueryTemplate.T1.validate(
                    Map.of("from", "2026-12-01", "to", "2026-12-02", "limit", "99")))
        .hasMessageContaining("between 1 and 50");
    assertThatThrownBy(
            () ->
                QueryTemplate.T1.validate(
                    Map.of("from", "2026-12-01", "to", "2026-12-02", "limit", "ten")))
        .hasMessageContaining("integer");
  }

  @Test
  void unknownParametersAndBadRegionsAreRejected() {
    assertThatThrownBy(() -> QueryTemplate.T2.validate(Map.of("sql", "1;")))
        .hasMessageContaining("not a parameter");
    assertThatThrownBy(() -> QueryTemplate.T2.validate(Map.of("regionId", "R01' OR 1=1")))
        .hasMessageContaining("region id");
    assertThat(QueryTemplate.T2.validate(null).params()).containsEntry("days", 7);
    assertThatThrownBy(
            () -> QueryTemplate.T4.validate(Map.of("from", "2026-12-01", "to", "2026-12-02")))
        .hasMessageContaining("regionId");
    assertThat(QueryTemplate.T3.validate(Map.of("date", "2026-12-10", "regionId", "R01")).params())
        .containsEntry("regionId", "R01");
    assertThat(QueryTemplate.T3.description()).isNotBlank();
    assertThat(QueryTemplate.T4.params()).hasSize(3);
  }

  @Test
  void queryExecution_states() {
    assertThat(QueryExecution.pending("q", QueryExecution.RUNNING).done()).isFalse();
    assertThat(QueryExecution.failed("q", "boom").done()).isTrue();
    assertThat(new QueryNotFoundException("q")).hasMessageContaining("q");
    assertThat(new UnsupportedTemplateException(QueryTemplate.T3, "postgres"))
        .hasMessageContaining("T3");
  }
}
