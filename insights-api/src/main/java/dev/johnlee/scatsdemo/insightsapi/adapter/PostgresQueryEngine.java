package dev.johnlee.scatsdemo.insightsapi.adapter;

import dev.johnlee.scatsdemo.insightsapi.app.QueryEngine;
import dev.johnlee.scatsdemo.insightsapi.domain.QueryExecution;
import dev.johnlee.scatsdemo.insightsapi.domain.QueryTemplate;
import dev.johnlee.scatsdemo.insightsapi.domain.ValidatedQuery;
import java.sql.ResultSetMetaData;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Local engine: runs T1, T2 and T4 over PostgreSQL hot data (last 48 h) with the same async
 * contract as Athena. T3 needs the daily files in the lake, so it is AWS-only. Results are kept in
 * memory for an hour (local single-instance use only).
 */
public class PostgresQueryEngine implements QueryEngine {

  static final Duration RETENTION = Duration.ofHours(1);

  private final JdbcClient jdbc;
  private final ExecutorService executor;
  private final Clock clock;
  private final Map<String, Entry> executions = new ConcurrentHashMap<>();

  record Entry(QueryExecution execution, Instant at) {}

  public PostgresQueryEngine(JdbcClient jdbc, ExecutorService executor, Clock clock) {
    this.jdbc = jdbc;
    this.executor = executor;
    this.clock = clock;
  }

  @Override
  public String name() {
    return "postgres";
  }

  @Override
  public boolean supports(QueryTemplate template) {
    return template != QueryTemplate.T3;
  }

  @Override
  public String start(ValidatedQuery query) {
    String id = UUID.randomUUID().toString();
    executions.put(
        id, new Entry(QueryExecution.pending(id, QueryExecution.QUEUED), clock.instant()));
    executor.submit(() -> run(id, query));
    return id;
  }

  void run(String id, ValidatedQuery query) {
    executions.put(
        id, new Entry(QueryExecution.pending(id, QueryExecution.RUNNING), clock.instant()));
    try {
      List<String> columns = new ArrayList<>();
      List<List<String>> rows = new ArrayList<>();
      jdbc.sql(SqlTemplates.load("postgres", query.template()))
          .params(parameters(query))
          .query(
              rs -> {
                ResultSetMetaData md = rs.getMetaData();
                if (columns.isEmpty()) {
                  for (int i = 1; i <= md.getColumnCount(); i++) {
                    columns.add(md.getColumnLabel(i));
                  }
                }
                List<String> row = new ArrayList<>();
                for (int i = 1; i <= md.getColumnCount(); i++) {
                  Object v = rs.getObject(i);
                  row.add(v == null ? null : v.toString());
                }
                rows.add(row);
              });
      executions.put(
          id,
          new Entry(
              new QueryExecution(id, QueryExecution.SUCCEEDED, null, columns, rows, 0L),
              clock.instant()));
    } catch (RuntimeException e) {
      executions.put(id, new Entry(QueryExecution.failed(id, e.getMessage()), clock.instant()));
    }
  }

  static Map<String, Object> parameters(ValidatedQuery q) {
    Map<String, Object> out = new HashMap<>();
    Map<String, Object> p = q.params();
    out.put("region", p.get("regionId") == null ? "" : p.get("regionId"));
    if (p.get("from") instanceof LocalDate from) {
      out.put("from", from.atStartOfDay().atOffset(ZoneOffset.UTC));
    }
    if (p.get("to") instanceof LocalDate to) {
      out.put("toExclusive", to.plusDays(1).atStartOfDay().atOffset(ZoneOffset.UTC));
    }
    if (p.containsKey("limit")) {
      out.put("limit", p.get("limit"));
    }
    if (p.containsKey("days")) {
      out.put("days", p.get("days"));
    }
    return out;
  }

  @Override
  public Optional<QueryExecution> get(String queryId) {
    Instant cutoff = clock.instant().minus(RETENTION);
    executions.values().removeIf(e -> e.at().isBefore(cutoff));
    return Optional.ofNullable(executions.get(queryId)).map(Entry::execution);
  }
}
