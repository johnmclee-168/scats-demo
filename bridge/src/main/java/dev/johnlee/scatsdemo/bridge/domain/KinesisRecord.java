package dev.johnlee.scatsdemo.bridge.domain;

/**
 * A record to put on Kinesis: partition key (siteId, keeps per-site order on a shard) and the JSON
 * payload, newline-terminated so Firehose writes newline-delimited JSON to S3 raw/.
 */
public record KinesisRecord(String partitionKey, byte[] data) {}
