# ADR-003: Apache Iceberg for curated lake tables

- **Status:** Accepted (2026-12-10)
- **Related:** FR-08, FR-09, FR-12 (replay drill), NFR-04

## Context

Curated data must stay correct when:
- the same events arrive twice (at-least-once delivery, replay drill);
- events arrive late (link-loss drill);
- the daily file corrects stream data (reconciliation).

Plain Parquet files are append-only. Fixing duplicates means rewriting whole partitions by hand.

## Decision

Write curated tables as **Apache Iceberg** tables in the Glue Data Catalog.
- Glue writes them with **`MERGE INTO`** on the key columns.
- Athena queries them.
- Partition by `date` and `region`.

## Options considered

| Option | Pros | Cons |
| --- | --- | --- |
| **Iceberg (chosen)** | `MERGE`/upsert, ACID commits, time travel for audits, schema evolution, hidden partitioning; native support in Glue and Athena | Snapshots and metadata need maintenance (expire snapshots, compaction) |
| Plain Parquet | Simplest; cheapest | No upserts: duplicates or manual partition rewrites |
| Apache Hudi | Upserts; streaming-oriented | Less natural fit with Athena SQL `MERGE`; more configuration |
| Delta Lake | Mature in Spark | Less native in Athena and Glue than Iceberg |

## Consequences

- **Good:**
  - The replay drill proves "no double counting" directly: totals are unchanged after a replay.
  - Time travel shows what a table looked like before a correction.
- **Bad:**
  - Snapshots must be expired. A small maintenance step in the Glue job (or an Athena `OPTIMIZE`/`VACUUM`) keeps metadata and storage small.
- **Cost:** negligible at demo volumes. Athena scans stay tiny because of partition pruning.

## Revisit when

- Data volumes need streaming upserts with sub-minute freshness.
