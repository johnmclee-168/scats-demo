package dev.johnlee.scatsdemo.insightsapi.domain;

import java.util.List;

/** State of an asynchronous query; {@code columns}/{@code rows} are set once it has succeeded. */
public record QueryExecution(
    String queryId,
    String status,
    String error,
    List<String> columns,
    List<List<String>> rows,
    Long bytesScanned) {

  public static final String QUEUED = "QUEUED";
  public static final String RUNNING = "RUNNING";
  public static final String SUCCEEDED = "SUCCEEDED";
  public static final String FAILED = "FAILED";

  public static QueryExecution pending(String id, String status) {
    return new QueryExecution(id, status, null, null, null, null);
  }

  public static QueryExecution failed(String id, String error) {
    return new QueryExecution(id, FAILED, error, null, null, null);
  }

  public boolean done() {
    return SUCCEEDED.equals(status) || FAILED.equals(status);
  }
}
