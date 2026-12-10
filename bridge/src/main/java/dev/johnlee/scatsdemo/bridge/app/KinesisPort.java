package dev.johnlee.scatsdemo.bridge.app;

import dev.johnlee.scatsdemo.bridge.domain.KinesisRecord;
import java.util.List;

/** Port to Kinesis Data Streams. */
public interface KinesisPort {

  /** Maximum records per PutRecords call (Kinesis limit). */
  int MAX_BATCH = 500;

  /**
   * Puts a batch and returns the indexes (into {@code records}) that failed, for example because of
   * {@code ProvisionedThroughputExceededException}. An empty list means everything succeeded.
   */
  List<Integer> putRecords(List<KinesisRecord> records);
}
