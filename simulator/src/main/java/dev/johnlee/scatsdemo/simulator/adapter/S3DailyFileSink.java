package dev.johnlee.scatsdemo.simulator.adapter;

import dev.johnlee.scatsdemo.simulator.app.DailyFileSink;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;

/**
 * Writes daily files to the lake's landing zone: {@code landing/region=<id>/date=<day>/counts.csv}.
 * A single PUT replaces the object atomically; re-writing a day is idempotent.
 */
public class S3DailyFileSink implements DailyFileSink {

  private final S3Client s3;
  private final String bucket;

  public S3DailyFileSink(S3Client s3, String bucket) {
    this.s3 = s3;
    this.bucket = bucket;
  }

  static String key(String regionId, LocalDate date) {
    return "landing/region=" + regionId + "/date=" + date + "/counts.csv";
  }

  @Override
  public String write(String regionId, LocalDate date, List<String> lines) {
    String key = key(regionId, date);
    s3.putObject(
        b -> b.bucket(bucket).key(key).contentType("text/csv"),
        RequestBody.fromString(String.join("\n", lines) + "\n", StandardCharsets.UTF_8));
    return "s3://" + bucket + "/" + key;
  }
}
