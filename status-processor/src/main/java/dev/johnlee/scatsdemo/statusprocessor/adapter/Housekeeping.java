package dev.johnlee.scatsdemo.statusprocessor.adapter;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Purges deduplication keys older than 7 days (longer than any replay window, ADR-008). */
@Component
public class Housekeeping {

  private final JdbcClient jdbc;

  public Housekeeping(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Scheduled(cron = "${app.housekeeping.cron:0 15 * * * *}")
  public int purgeProcessedEvents() {
    return jdbc.sql("DELETE FROM processed_event WHERE processed_at < now() - interval '7 days'")
        .update();
  }
}
