# ADR-008: At-least-once delivery with idempotent consumers

- **Status:** Accepted (2026-12-10)
- **Related:** NFR-04, ADR-001, ADR-003

## Context

Events cross several systems: simulator → Kafka → status processor → PostgreSQL, and Kafka → bridge → Kinesis → Firehose → S3 → Glue → Iceberg. Retries, crashes, replays and late events are normal. The demo must show that counts are never doubled and status is never rolled back.

## Decision

- **Delivery is at least once between systems.** No component tries to guarantee exactly-once across system boundaries.
- **Every event carries a unique `eventId`.**
- **Consumers are idempotent:**
  - **Status processor:** uses exactly-once processing *inside* Kafka Streams. At the PostgreSQL boundary it deduplicates on `eventId` (`processed_event` table), and its status upserts apply only if the incoming `eventTime` is newer than `last_event_time`.
  - **Bridge:** commits Kafka offsets only after Kinesis accepts the records. A crash causes a re-send, never a loss.
  - **Glue job:** deduplicates on `eventId` within each batch, and uses `MERGE INTO` against curated tables (ADR-003).
- **Writes from users** (notes) carry an `Idempotency-Key`, unique in the database.

## Options considered

| Option | Pros | Cons |
| --- | --- | --- |
| **At-least-once + idempotent consumers (chosen)** | Simple, robust, works across any systems; testable | Each consumer needs a dedupe key and a guard |
| Exactly-once end to end | Appealing on paper | Not achievable across Kafka, Kinesis, S3 and PostgreSQL without distributed transactions; often an illusion |
| At-most-once | Simplest | Loses data on failure; unacceptable for counts |

## Consequences

- **Good:** the duplicate, late and replay scenarios (E2E-05, E2E-13) prove correctness directly.
- **Bad:**
  - The deduplication table and keys need housekeeping (`processed_event` rows purged after 7 days, longer than any replay window).
  - Any replay older than the dedupe window must go through the Iceberg `MERGE` path, which is idempotent by key anyway.

## Revisit when

- A downstream system cannot be made idempotent. Then add an outbox or transactional bridge for that path only.
