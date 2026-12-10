package dev.johnlee.scatsdemo.insightsapi.domain;

/** Unknown or expired query id; rendered as 404. */
public class QueryNotFoundException extends RuntimeException {

  public QueryNotFoundException(String id) {
    super("query '" + id + "' not found");
  }
}
