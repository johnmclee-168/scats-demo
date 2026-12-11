package dev.johnlee.scatsdemo.statusprocessor;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/** Helpers for the sink integration test. */
final class JdbcStatusSinkTestSupport {

  private JdbcStatusSinkTestSupport() {}

  static OffsetDateTime ts(Instant i) {
    return OffsetDateTime.ofInstant(i, ZoneOffset.UTC);
  }
}
