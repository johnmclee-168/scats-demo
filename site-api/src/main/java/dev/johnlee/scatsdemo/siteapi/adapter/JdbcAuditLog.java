package dev.johnlee.scatsdemo.siteapi.adapter;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.johnlee.scatsdemo.siteapi.app.AuditLog;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Writes audit records in the same transaction as the change they describe. */
@Repository
class JdbcAuditLog implements AuditLog {

  private final JdbcClient jdbc;
  private final ObjectMapper json;

  JdbcAuditLog(JdbcClient jdbc, ObjectMapper json) {
    this.jdbc = jdbc;
    this.json = json;
  }

  @Override
  public void record(String actorSub, String action, String target, Map<String, Object> detail) {
    try {
      jdbc.sql(
              "INSERT INTO audit_log (actor_sub, action, target, detail) VALUES (:a, :act, :t, CAST(:d AS jsonb))")
          .param("a", actorSub)
          .param("act", action)
          .param("t", target)
          .param("d", json.writeValueAsString(detail))
          .update();
    } catch (JsonProcessingException e) {
      throw new IllegalArgumentException("audit detail is not serialisable", e);
    }
  }
}
