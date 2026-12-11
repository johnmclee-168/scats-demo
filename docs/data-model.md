# Data Model

> John Lee SCATS Demo is a personal learning project using synthetic data. It is not affiliated with, endorsed by or connected to Transport for NSW. SCATS is a product of Transport for NSW.

This document describes the data, not the code. The DDL is written in STAGE `site-api` (Flyway migrations) and must match this document. ADR-002 explains PostgreSQL + PostGIS, and ADR-003 explains Iceberg.

## 1. Conventions

- All timestamps are `timestamptz`, stored and exchanged in **UTC**, as ISO 8601 in JSON.
- Identifiers are strings with a type prefix, readable in logs and demos: `R01` (region), `R01-S001` (site), `R01-S001-A1` (approach), `R01-S001-A1-D1` (detector). End-to-end tests prefix them with their `runId`.
- The seeded network is deterministic and shared by the simulator and the database seed (`events/.../Ids.java`): 3 regions × 40 sites × 4 approaches; approach `a` of site `s` has `1 + ((s + a) % 2)` detectors (6 per site, 720 in total); `D1` of each approach is strategic. Migration `V3__real_intersections.sql` places each seeded site on a real signalised intersection from OpenStreetMap (ODbL, see `docs/data-sources.md`): the 40 nearest each centre (Parramatta, Sydney Town Hall, Liverpool), numbered north to south then west to east. Ids are unchanged, so the simulator and events are unaffected; only `name` and `geom` moved, `version` was bumped and `lga` reset for re-enrichment.
- Coordinates are WGS84 (SRID 4326), stored as `geometry(Point, 4326)`.
- Every table has `created_at`. Tables changed by users also have `updated_at` and `version` (optimistic locking).

## 2. Operational store: PostgreSQL 16 + PostGIS

```mermaid
erDiagram
  REGION ||--o{ SITE : contains
  SITE ||--o{ APPROACH : has
  APPROACH ||--o{ DETECTOR : has
  DETECTOR ||--o{ DETECTOR_COUNT : records
  SITE ||--|| SITE_STATUS : "current state"
  SITE ||--o{ ALERT : raises
  SITE ||--o{ SITE_NOTE : "annotated by"
```

### region
| Column | Type | Constraints / notes |
| --- | --- | --- |
| `region_id` | text | PK |
| `name` | text | not null |
| `link_state` | text | `UP` or `LINK_LOST`; not null; default `UP` |
| `last_heartbeat_at` | timestamptz | nullable; updated by the status processor |
| `created_at` | timestamptz | not null |

### site
| Column | Type | Constraints / notes |
| --- | --- | --- |
| `site_id` | text | PK |
| `region_id` | text | FK → region; not null |
| `name` | text | not null |
| `geom` | geometry(Point, 4326) | not null; **GiST index** |
| `lga` | text | nullable; filled by ArcGIS enrichment |
| `lga_checked_at` | timestamptz | nullable; drives the enrichment retry |
| `created_at`, `updated_at` | timestamptz | not null |
| `version` | bigint | not null; optimistic locking |

Indexes: GiST on `geom`; B-tree on `region_id`; partial index on `lga_checked_at` `WHERE lga IS NULL` (the retry queue).

### approach
| Column | Type | Constraints / notes |
| --- | --- | --- |
| `approach_id` | text | PK |
| `site_id` | text | FK → site; not null |
| `direction` | text | `N`, `S`, `E` or `W`; not null |

### detector
| Column | Type | Constraints / notes |
| --- | --- | --- |
| `detector_id` | text | PK |
| `approach_id` | text | FK → approach; not null |
| `is_strategic` | boolean | not null; DS is calculated for strategic detectors only |
| `installed_at` | timestamptz | not null |

### detector_count (hot data, last 48 h)
| Column | Type | Constraints / notes |
| --- | --- | --- |
| `detector_id` | text | part of PK |
| `interval_start` | timestamptz | part of PK |
| `interval_seconds` | int | 60 or 900; part of PK |
| `volume` | int | ≥ 0 |
| `occupancy_pct` | numeric(5,2) | 0–100 |
| `ds` | numeric(5,3) | nullable; strategic detectors only. Estimate = occupancy fraction ÷ the site's last green ratio (default 0.5), capped at 1.5 (a simplification for synthetic data) |
| `quality_flag` | text | `OK`, `STUCK` (10 identical non-zero occupancy readings) or `DEAD` (10 zero readings); `SUSPECT` reserved |
| `samples` | int | number of 1-minute samples merged into a 15-minute row |

- PK `(detector_id, interval_seconds, interval_start)`.
- **Range-partitioned by day** on `interval_start`. Partitions older than 48 h are **dropped** (no bulk `DELETE`).
- Window functions give the rolling averages for the API.

### site_status (one row per site)
| Column | Type | Constraints / notes |
| --- | --- | --- |
| `site_id` | text | PK, FK → site |
| `mode` | text | `MASTERLINK`, `FLEXILINK`, `ISOLATED` or `FLASH` |
| `mode_since` | timestamptz | not null |
| `last_event_time` | timestamptz | not null; **the upsert guard**: an update applies only if the incoming `eventTime` > `last_event_time` |
| `last_heartbeat_at` | timestamptz | nullable; latest heartbeat seen for the site |
| `faulty_detectors` | int | not null; default 0 |
| `green_ratio` | numeric(4,3) | nullable; latest green ratio from `CycleReport`, used for the DS estimate |
| `version` | bigint | not null |

### alert
| Column | Type | Constraints / notes |
| --- | --- | --- |
| `alert_id` | uuid | PK |
| `site_id` | text | FK → site |
| `type` | text | `LINK_LOST`, `DETECTOR_STUCK`, `DETECTOR_DEAD` or `MODE_CHANGE` (a controller reported a degraded mode: `detail` is the mode; `FLASH` is CRITICAL, `ISOLATED`/`FLEXILINK` WARN; at most one open per site, closed when the site returns to `MASTERLINK`) |
| `severity` | text | `INFO`, `WARN` or `CRITICAL` |
| `opened_at` | timestamptz | not null |
| `closed_at` | timestamptz | nullable |
| `acknowledged_at`, `acknowledged_by`, `acknowledged_by_sub` | timestamptz, text, text | nullable; set once by the first operator acknowledgement (V4); acknowledging does not close the alert |
| `ack_comment` | text | nullable, at most 500 characters |

- **Partial index** on `(site_id)` `WHERE closed_at IS NULL` (open alerts).
- A unique partial index on `(site_id, type)` `WHERE closed_at IS NULL`, so only one open alert of each type per site.

### site_note (audited write)
| Column | Type | Constraints / notes |
| --- | --- | --- |
| `note_id` | uuid | PK |
| `site_id` | text | FK → site |
| `idempotency_key` | text | **unique**; repeated requests return the original note |
| `author_sub` | text | the token subject (`sub`); not null |
| `author_name` | text | display name at the time of writing (V4); null for older notes |
| `text` | text | 1–2,000 characters |
| `created_at` | timestamptz | not null |

### audit_log
| Column | Type | Constraints / notes |
| --- | --- | --- |
| `audit_id` | bigserial | PK |
| `actor_sub` | text | token subject of the user |
| `action` | text | `site.create`, `site.rename`, `site.delete`, `region.create`, `region.delete`, `note.create` |
| `target` | text | for example `site:R01-S001` |
| `detail` | jsonb | action-specific detail (for example the `noteId`) |
| `at` | timestamptz | written in the same transaction as the change |

### processed_event (consumer deduplication)
| Column | Type | Constraints / notes |
| --- | --- | --- |
| `event_id` | uuid | PK |
| `processed_at` | timestamptz | not null; rows older than 7 days are purged |

### Query performance notes

Captured in STAGE `site-api` on the local stack (PostgreSQL 16 + PostGIS 3.5, 120 seeded sites) with `EXPLAIN (ANALYZE, BUFFERS)` after `ANALYZE`.

| Query | Plan | Note |
| --- | --- | --- |
| Sites in a bounding box (`geom && ST_MakeEnvelope(...)`) | **Seq Scan** on `site`, 40 rows, 4 shared buffers, ~3 ms | At 120 rows the whole table fits in 4 pages, so the planner correctly prefers a sequential scan over the GiST index. With thousands of sites the same predicate switches to a Bitmap Index Scan on `site_geom_gist`. The query is written so the index *can* be used (`&&` with a constant envelope, no function on `geom`). |
| Nearest sites (`ORDER BY geom <-> point LIMIT 5`) | **Index Scan using `site_geom_gist`**, `Order By: geom <-> ...` | KNN ordering is answered from the GiST index; no sort of the whole table. |
| Recent counts for a detector (last 2 h) | `Append` with **`Subplans Removed: 4`** | Run-time partition pruning: only today's daily partition is scanned. Old partitions are dropped by `maintain_detector_count_partitions()` instead of `DELETE`. |
| Open alerts for a site | **Index Scan using `alert_one_open_uq`** | The partial unique index (`WHERE closed_at IS NULL`) both enforces one open alert per type and serves the open-alert lookup. |
| Site list pagination | Keyset: `site_id > :after ORDER BY site_id LIMIT n+1` on the primary key | No `OFFSET` scan; page cost stays constant as the cursor advances. |

## 3. Events (Avro, `schemas/avro/`)

Every event has these common fields:

| Field | Type | Notes |
| --- | --- | --- |
| `eventId` | string (UUID) | Deduplication key |
| `siteId` | string | **Kafka and Kinesis partition key** |
| `regionId` | string | |
| `eventTime` | timestamp-millis (UTC) | When it happened in the field |
| `producedAt` | timestamp-millis (UTC) | When the simulator sent it |
| `schemaVersion` | int | |

| Event | Extra fields |
| --- | --- |
| `DetectorCount` | `detectorId`, `intervalStart`, `intervalSeconds`, `volume`, `occupancyPct`. v2 adds an optional `qualityFlag` with a default, to demonstrate backward-compatible evolution. |
| `CycleReport` | `cycleSeconds`, `greenRatio` (share of the cycle that is green for the main movement, 0–1). The status processor combines it with occupancy to estimate DS (a documented simplification, not a real traffic algorithm). |
| `ControllerEvent` | `type` (`MODE_CHANGE`, `DETECTOR_FAULT`, `ALARM`), `modeBefore`, `modeAfter`, `detail` |
| `Heartbeat` | `sequence` (per site, increasing) |

### Kafka topics

| Topic | Partitions | Key | Retention | Notes |
| --- | --- | --- | --- | --- |
| `scats-demo.detector-count.v1` | 6 | `siteId` | 7 days | |
| `scats-demo.cycle-report.v1` | 6 | `siteId` | 7 days | |
| `scats-demo.controller-event.v1` | 6 | `siteId` | 7 days | |
| `scats-demo.heartbeat.v1` | 6 | `siteId` | 1 day | A region counts as lost when none of its sites has sent a heartbeat for 30 s |
| `scats-demo.dlq.v1` | 1 | — | 7 days | Unparseable or rejected events, with the reason in headers |

Consumer groups: `status-processor`, `bridge`. A version suffix (`.v1`) on a topic name changes only for an incompatible schema change.

## 4. Data lake (S3 + Glue Data Catalog + Iceberg)

| Zone | Format | Layout | Lifecycle |
| --- | --- | --- | --- |
| `landing/` | Daily CSV per region | `landing/region=R01/date=2026-12-10/counts.csv` | 7 days |
| `raw/` | Firehose JSON (newline-delimited) | `raw/dt=2026-12-10/hour=09/…` | 7 days |
| `quarantine/` | As received, plus `reason` and `source` | `quarantine/dt=…/` | 7 days |
| `curated/` | Iceberg (Parquet) | Managed by Iceberg; partitioned by `date`, `region` | Kept (small, synthetic) |
| `athena-results/` | Athena output | Per workgroup | 7 days |

### Curated tables (Glue database `scats_demo_curated`)

| Table | Grain | Key columns | Measures |
| --- | --- | --- | --- |
| `detector_minute` | detector × minute | `detector_id`, `interval_start` | `volume`, `occupancy_pct`, `event_id`. Every new minute is MERGEd here first, so replays and late events are idempotent |
| `detector_interval` | detector × 15-min interval | `detector_id`, `interval_start` | `volume`, `occupancy_pct`, `quality_flag`, `source` (`stream` or `file`) |
| `site_hourly` | site × hour | `site_id`, `hour_start` | `volume`, `mean_ds`, `congestion_index` |
| `controller_event` | event | `event_id` | `site_id`, `event_time`, `type`, `mode_before`, `mode_after` |
| `dq_result` | rule × run | `run_id`, `rule` | `passed`, `rows_checked`, `rows_failed` |
| `reconciliation` | site × day | `site_id`, `date` | `stream_volume`, `file_volume`, `difference`, `status` |

The Glue job writes with **`MERGE INTO`** on the key columns, so replays and late data update rows instead of duplicating them. Because job bookmarks only read *new* raw objects, the job never builds a 15-minute bucket from one batch: it merges the batch's minutes into `detector_minute`, then recomputes `detector_interval` and `site_hourly` for every affected detector-day from the full minute table.

### Data-quality rules (Glue Data Quality)
1. **Completeness:** one daily file per region per day.
2. `volume ≥ 0`; `0 ≤ occupancy_pct ≤ 100`.
3. Every `detector_id` exists in the configuration snapshot.
4. No duplicate `(detector_id, interval_start)` after deduplication.
5. Stream vs file difference per site per day within 1% (reconciliation).

### Athena query templates (the only SQL the Insights API runs)

| ID | Question | Parameters (validated) |
| --- | --- | --- |
| T1 | Most congested sites over a date range | `from`, `to` (≤ 31 days), `limit` (≤ 50), optional `regionId` |
| T2 | Faulty detectors in the last N days | `days` (1–7), optional `regionId` |
| T3 | Stream vs file reconciliation for a day | `date`, optional `regionId` |
| T4 | DS distribution at peak hours | `from`, `to`, `regionId` |

Every template filters on the partition columns, so Athena scans only the needed partitions.
