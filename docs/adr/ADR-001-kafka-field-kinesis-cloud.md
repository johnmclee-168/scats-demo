# ADR-001: Kafka near the field, Kinesis as the cloud entry

- **Status:** Accepted (2026-12-10)
- **Related:** FR-07, NFR-10, NFR-12, ADR-008, ADR-009

## Context

Traffic systems like the one this demo is modelled on are self-hosted by customers worldwide: regions and their controllers run on the customer's premises or in the customer's own cloud. A cloud data platform then needs that data for analytics.

The demo has to show **both** event-streaming technologies named in the target job advertisement (Kafka and Kinesis), without building something artificial.

## Decision

- **Kafka (KRaft, in Docker) is the operational event bus on the field side.** It provides:
  - per-site ordering (partition key `siteId`);
  - 7-day retention for **replay**;
  - several independent consumers (the status processor and the bridge).
- **Kinesis Data Streams is the entry point into the AWS data lake.** It's fully managed and integrates natively with Firehose and S3.
- **A Java bridge** forwards Kafka records to Kinesis at least once. It commits Kafka offsets only after Kinesis has accepted the records, and retries only the failed records of a `PutRecords` call.

## Options considered

| Option | Pros | Cons |
| --- | --- | --- |
| **Kafka at the field + Kinesis in the cloud (chosen)** | Matches the self-hosted/cloud split; field side works when the cloud is down; demonstrates both | Two systems; a bridge to operate |
| Kafka only (MSK in AWS) | One technology; Kafka Connect S3 sink | MSK is costly (cluster-hours) and breaks the USD $100 cap; doesn't show Kinesis |
| Kinesis only | Simplest in AWS | The field side would depend on AWS; no on-premises story; doesn't show Kafka |
| AWS IoT Core + Kinesis | Device identity, MQTT | Models devices rather than region computers; more setup than value here |

## Consequences

- **Good:**
  - The field side runs and keeps state when the cloud side is unavailable (NFR-12).
  - Replay is a Kafka offset reset, which the replay drill demonstrates.
- **Cost:** Kinesis provisioned with one shard (about 1 MB/s or 1,000 records/s of writes). The demo's peak is about 1,000 detectors × 1 per minute plus 120 heartbeats per 5 s, around 40 records/s, well within one shard.
- **Bad:**
  - The bridge is extra code and an extra failure point. Its lag is monitored (NFR-11).
  - Delivery is at least once, so every downstream consumer must be idempotent (ADR-008).

## Revisit when

- Everything moves into one cloud account: then choose one system (MSK or Kinesis), based on ecosystem needs and cost.
- Throughput exceeds a few shards, or many cloud consumers need Kafka semantics.
