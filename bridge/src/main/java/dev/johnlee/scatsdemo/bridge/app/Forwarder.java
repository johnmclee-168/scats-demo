package dev.johnlee.scatsdemo.bridge.app;

import dev.johnlee.scatsdemo.bridge.domain.EventJson;
import dev.johnlee.scatsdemo.bridge.domain.KinesisRecord;
import dev.johnlee.scatsdemo.events.TrafficEvent;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * At-least-once forwarding of a polled batch to Kinesis (ADR-001, ADR-008): split into chunks of
 * 500, retry only the failed records with exponential backoff, and report success only when every
 * record was accepted. The caller commits Kafka offsets only after success, so a crash or a
 * permanent failure causes a re-send, never a loss; duplicates are removed downstream on eventId.
 */
public class Forwarder {

  private static final Logger log = LoggerFactory.getLogger(Forwarder.class);

  /** Sleep abstraction so tests do not wait. */
  public interface Sleeper {
    void sleep(Duration d) throws InterruptedException;
  }

  private final KinesisPort kinesis;
  private final Sleeper sleeper;
  private final int maxAttempts;
  private final Duration baseBackoff;

  public Forwarder(KinesisPort kinesis, Sleeper sleeper, int maxAttempts, Duration baseBackoff) {
    this.kinesis = kinesis;
    this.sleeper = sleeper;
    this.maxAttempts = maxAttempts;
    this.baseBackoff = baseBackoff;
  }

  /** Returns true when every event was accepted by Kinesis. */
  public boolean forward(List<TrafficEvent> events) throws InterruptedException {
    List<KinesisRecord> records = events.stream().map(EventJson::toRecord).toList();
    for (int from = 0; from < records.size(); from += KinesisPort.MAX_BATCH) {
      List<KinesisRecord> chunk =
          records.subList(from, Math.min(records.size(), from + KinesisPort.MAX_BATCH));
      if (!putWithRetries(chunk)) {
        return false;
      }
    }
    return true;
  }

  private boolean putWithRetries(List<KinesisRecord> chunk) throws InterruptedException {
    List<KinesisRecord> pending = chunk;
    for (int attempt = 1; attempt <= maxAttempts; attempt++) {
      List<Integer> failed = kinesis.putRecords(pending);
      if (failed.isEmpty()) {
        return true;
      }
      List<KinesisRecord> retry = new ArrayList<>(failed.size());
      for (int i : failed) {
        retry.add(pending.get(i));
      }
      log.warn(
          "{} of {} records failed (attempt {}/{}); retrying only those",
          retry.size(),
          pending.size(),
          attempt,
          maxAttempts);
      pending = retry;
      if (attempt < maxAttempts) {
        sleeper.sleep(baseBackoff.multipliedBy(1L << Math.min(attempt - 1, 6)));
      }
    }
    return false;
  }
}
