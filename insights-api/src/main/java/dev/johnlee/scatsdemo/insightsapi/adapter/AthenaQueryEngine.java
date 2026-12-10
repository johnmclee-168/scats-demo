package dev.johnlee.scatsdemo.insightsapi.adapter;

import dev.johnlee.scatsdemo.insightsapi.app.QueryEngine;
import dev.johnlee.scatsdemo.insightsapi.domain.QueryExecution;
import dev.johnlee.scatsdemo.insightsapi.domain.QueryTemplate;
import dev.johnlee.scatsdemo.insightsapi.domain.ValidatedQuery;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import software.amazon.awssdk.services.athena.AthenaClient;
import software.amazon.awssdk.services.athena.model.ColumnInfo;
import software.amazon.awssdk.services.athena.model.Datum;
import software.amazon.awssdk.services.athena.model.GetQueryExecutionResponse;
import software.amazon.awssdk.services.athena.model.InvalidRequestException;
import software.amazon.awssdk.services.athena.model.QueryExecutionState;
import software.amazon.awssdk.services.athena.model.Row;

/**
 * Runs templates on Athena in a scan-limited workgroup (results location and encryption are
 * enforced by the workgroup). Values go in as execution parameters, never concatenated into SQL;
 * the only inlined values are validated integers (LIMIT, day counts) and the configured database.
 * Status is read from Athena on every poll, so the API stays stateless.
 */
public class AthenaQueryEngine implements QueryEngine {

  static final int MAX_ROWS = 1000;

  private final AthenaClient athena;
  private final String workgroup;
  private final String database;

  public AthenaQueryEngine(AthenaClient athena, String workgroup, String database) {
    if (!database.matches("[a-z0-9_]{1,64}")) {
      throw new IllegalArgumentException("invalid Glue database name");
    }
    this.athena = athena;
    this.workgroup = workgroup;
    this.database = database;
  }

  @Override
  public String name() {
    return "athena";
  }

  @Override
  public boolean supports(QueryTemplate template) {
    return true;
  }

  /** SQL text plus its positional parameters, in order. */
  record Prepared(String sql, List<String> parameters) {}

  Prepared prepare(ValidatedQuery q) {
    Map<String, Object> p = q.params();
    String sql = SqlTemplates.load("athena", q.template()).replace("${db}", database);
    String region = quote(p.get("regionId") == null ? "" : (String) p.get("regionId"));
    List<String> params =
        switch (q.template()) {
          case T1 -> {
            sql = sql.replace("${limit}", Integer.toString((Integer) p.get("limit")));
            yield List.of(quote(p.get("from")), quote(p.get("to")), region, region);
          }
          case T2 -> {
            sql = sql.replace("${days}", Integer.toString((Integer) p.get("days")));
            yield List.of(region, region);
          }
          case T3 -> List.of(quote(p.get("date")), region, region);
          case T4 -> List.of(quote(p.get("from")), quote(p.get("to")), region);
        };
    return new Prepared(sql, params);
  }

  /** Values are validated (dates, [A-Za-z0-9-] region ids) before they get here. */
  private static String quote(Object v) {
    String s = v instanceof LocalDate d ? d.toString() : String.valueOf(v);
    return "'" + s.replace("'", "''") + "'";
  }

  @Override
  public String start(ValidatedQuery query) {
    Prepared prepared = prepare(query);
    return athena
        .startQueryExecution(
            b ->
                b.queryString(prepared.sql())
                    .workGroup(workgroup)
                    .executionParameters(prepared.parameters()))
        .queryExecutionId();
  }

  @Override
  public Optional<QueryExecution> get(String queryId) {
    GetQueryExecutionResponse execution;
    try {
      execution = athena.getQueryExecution(b -> b.queryExecutionId(queryId));
    } catch (InvalidRequestException e) {
      return Optional.empty();
    }
    var q = execution.queryExecution();
    if (!workgroup.equals(q.workGroup())) {
      return Optional.empty(); // only queries started by this API's workgroup are visible
    }
    QueryExecutionState state = q.status().state();
    Long scanned = q.statistics() == null ? null : q.statistics().dataScannedInBytes();
    return Optional.of(
        switch (state) {
          case QUEUED -> QueryExecution.pending(queryId, QueryExecution.QUEUED);
          case RUNNING -> QueryExecution.pending(queryId, QueryExecution.RUNNING);
          case SUCCEEDED -> results(queryId, scanned);
          default -> QueryExecution.failed(queryId, q.status().stateChangeReason());
        });
  }

  private QueryExecution results(String queryId, Long scanned) {
    var response = athena.getQueryResults(b -> b.queryExecutionId(queryId).maxResults(MAX_ROWS));
    List<String> columns =
        response.resultSet().resultSetMetadata().columnInfo().stream()
            .map(ColumnInfo::name)
            .toList();
    List<List<String>> rows = new ArrayList<>();
    List<Row> all = response.resultSet().rows();
    for (int i = 1; i < all.size(); i++) { // the first row repeats the header
      rows.add(all.get(i).data().stream().map(Datum::varCharValue).toList());
    }
    return new QueryExecution(queryId, QueryExecution.SUCCEEDED, null, columns, rows, scanned);
  }
}
