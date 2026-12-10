package dev.johnlee.scatsdemo.insightsapi.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import dev.johnlee.scatsdemo.insightsapi.domain.QueryExecution;
import dev.johnlee.scatsdemo.insightsapi.domain.QueryTemplate;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.services.athena.AthenaClient;
import software.amazon.awssdk.services.athena.model.ColumnInfo;
import software.amazon.awssdk.services.athena.model.Datum;
import software.amazon.awssdk.services.athena.model.GetQueryExecutionRequest;
import software.amazon.awssdk.services.athena.model.GetQueryExecutionResponse;
import software.amazon.awssdk.services.athena.model.GetQueryResultsRequest;
import software.amazon.awssdk.services.athena.model.GetQueryResultsResponse;
import software.amazon.awssdk.services.athena.model.InvalidRequestException;
import software.amazon.awssdk.services.athena.model.QueryExecutionState;
import software.amazon.awssdk.services.athena.model.QueryExecutionStatistics;
import software.amazon.awssdk.services.athena.model.QueryExecutionStatus;
import software.amazon.awssdk.services.athena.model.ResultSet;
import software.amazon.awssdk.services.athena.model.ResultSetMetadata;
import software.amazon.awssdk.services.athena.model.Row;
import software.amazon.awssdk.services.athena.model.StartQueryExecutionRequest;
import software.amazon.awssdk.services.athena.model.StartQueryExecutionResponse;

/** Athena engine: parameters are passed separately (never in the SQL), statuses and results map. */
class AthenaQueryEngineTest {

  final AthenaClient athena = mock(AthenaClient.class, CALLS_REAL_METHODS);
  final AthenaQueryEngine engine =
      new AthenaQueryEngine(athena, "scats-demo", "scats_demo_curated");

  @Test
  void prepare_keepsValuesOutOfTheSql() {
    var p =
        engine.prepare(
            QueryTemplate.T1.validate(
                Map.of("from", "2026-12-01", "to", "2026-12-02", "limit", "5", "regionId", "R01")));
    assertThat(p.sql())
        .contains("FROM scats_demo_curated.site_hourly")
        .contains("LIMIT 5")
        .doesNotContain("R01")
        .doesNotContain("2026-12-01");
    assertThat(p.parameters()).containsExactly("'2026-12-01'", "'2026-12-02'", "'R01'", "'R01'");
    assertThat(engine.prepare(QueryTemplate.T2.validate(Map.of("days", "3"))).sql())
        .contains("-3, current_date");
    assertThat(engine.prepare(QueryTemplate.T3.validate(Map.of("date", "2026-12-10"))).parameters())
        .containsExactly("'2026-12-10'", "''", "''");
    assertThat(
            engine
                .prepare(
                    QueryTemplate.T4.validate(
                        Map.of("from", "2026-12-01", "to", "2026-12-02", "regionId", "R02")))
                .parameters())
        .containsExactly("'2026-12-01'", "'2026-12-02'", "'R02'");
    assertThat(engine.supports(QueryTemplate.T3)).isTrue();
    assertThat(engine.name()).isEqualTo("athena");
    assertThatThrownBy(() -> new AthenaQueryEngine(athena, "w", "bad;db"))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void start_usesWorkgroupAndExecutionParameters() {
    doReturn(StartQueryExecutionResponse.builder().queryExecutionId("abc-123-456").build())
        .when(athena)
        .startQueryExecution(any(StartQueryExecutionRequest.class));
    assertThat(engine.start(QueryTemplate.T3.validate(Map.of("date", "2026-12-10"))))
        .isEqualTo("abc-123-456");
    var captor = ArgumentCaptor.forClass(StartQueryExecutionRequest.class);
    org.mockito.Mockito.verify(athena).startQueryExecution(captor.capture());
    assertThat(captor.getValue().workGroup()).isEqualTo("scats-demo");
    assertThat(captor.getValue().executionParameters()).hasSize(3);
  }

  static GetQueryExecutionResponse execution(String workgroup, QueryExecutionState state) {
    return GetQueryExecutionResponse.builder()
        .queryExecution(
            q ->
                q.workGroup(workgroup)
                    .status(
                        QueryExecutionStatus.builder()
                            .state(state)
                            .stateChangeReason("why")
                            .build())
                    .statistics(
                        QueryExecutionStatistics.builder().dataScannedInBytes(1234L).build()))
        .build();
  }

  @Test
  void get_mapsStatesAndResults() {
    doReturn(
            execution("scats-demo", QueryExecutionState.RUNNING),
            execution("scats-demo", QueryExecutionState.FAILED),
            execution("other", QueryExecutionState.SUCCEEDED),
            execution("scats-demo", QueryExecutionState.QUEUED),
            execution("scats-demo", QueryExecutionState.SUCCEEDED))
        .when(athena)
        .getQueryExecution(any(GetQueryExecutionRequest.class));
    doReturn(
            GetQueryResultsResponse.builder()
                .resultSet(
                    ResultSet.builder()
                        .resultSetMetadata(
                            ResultSetMetadata.builder()
                                .columnInfo(ColumnInfo.builder().name("site_id").build())
                                .build())
                        .rows(
                            Row.builder()
                                .data(Datum.builder().varCharValue("site_id").build())
                                .build(),
                            Row.builder()
                                .data(Datum.builder().varCharValue("R01-S001").build())
                                .build())
                        .build())
                .build())
        .when(athena)
        .getQueryResults(any(GetQueryResultsRequest.class));
    assertThat(engine.get("q1").orElseThrow().status()).isEqualTo(QueryExecution.RUNNING);
    assertThat(engine.get("q1").orElseThrow().error()).isEqualTo("why");
    assertThat(engine.get("q1")).isEmpty();
    assertThat(engine.get("q1").orElseThrow().status()).isEqualTo(QueryExecution.QUEUED);
    var done = engine.get("q1").orElseThrow();
    assertThat(done.rows()).containsExactly(java.util.List.of("R01-S001"));
    assertThat(done.bytesScanned()).isEqualTo(1234L);
  }

  @Test
  void get_unknownIdIsEmpty() {
    doThrow(InvalidRequestException.builder().message("no").build())
        .when(athena)
        .getQueryExecution(any(GetQueryExecutionRequest.class));
    assertThat(engine.get("nope")).isEmpty();
  }
}
