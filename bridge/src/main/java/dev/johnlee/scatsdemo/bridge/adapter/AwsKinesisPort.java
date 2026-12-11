package dev.johnlee.scatsdemo.bridge.adapter;

import dev.johnlee.scatsdemo.bridge.app.KinesisPort;
import dev.johnlee.scatsdemo.bridge.domain.KinesisRecord;
import java.util.ArrayList;
import java.util.List;
import software.amazon.awssdk.core.SdkBytes;
import software.amazon.awssdk.services.kinesis.KinesisClient;
import software.amazon.awssdk.services.kinesis.model.PutRecordsRequest;
import software.amazon.awssdk.services.kinesis.model.PutRecordsRequestEntry;
import software.amazon.awssdk.services.kinesis.model.PutRecordsResponse;

/** Kinesis PutRecords with per-record failure reporting (partial failures are normal). */
public class AwsKinesisPort implements KinesisPort {

  private final KinesisClient client;
  private final String streamArn;

  public AwsKinesisPort(KinesisClient client, String streamArn) {
    this.client = client;
    this.streamArn = streamArn;
  }

  @Override
  public List<Integer> putRecords(List<KinesisRecord> records) {
    PutRecordsResponse response =
        client.putRecords(
            PutRecordsRequest.builder()
                .streamARN(streamArn)
                .records(
                    records.stream()
                        .map(
                            r ->
                                PutRecordsRequestEntry.builder()
                                    .partitionKey(r.partitionKey())
                                    .data(SdkBytes.fromByteArray(r.data()))
                                    .build())
                        .toList())
                .build());
    List<Integer> failed = new ArrayList<>();
    if (response.failedRecordCount() != null && response.failedRecordCount() > 0) {
      for (int i = 0; i < response.records().size(); i++) {
        if (response.records().get(i).errorCode() != null) {
          failed.add(i);
        }
      }
    }
    return failed;
  }
}
