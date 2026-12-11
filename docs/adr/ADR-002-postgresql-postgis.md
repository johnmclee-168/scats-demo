# ADR-002: PostgreSQL + PostGIS for the operational store

- **Status:** Accepted (2026-12-10)
- **Related:** FR-02, FR-04, NFR-02, NFR-04

## Context

The APIs need:
- **spatial queries** (sites in the map view, nearest sites);
- **relational joins** (site → approaches → detectors);
- **guarded concurrent updates** (status upserts that ignore late events; notes with optimistic locking);
- **short-window time series** (48 hours of counts with rolling averages).

The data is small: about 120 sites and 1,000 detectors.

## Decision

Use **PostgreSQL 16 with PostGIS**:
- locally in Docker;
- in AWS on **RDS `db.t4g.micro`**, single-AZ (ADR-009).

Migrations use Flyway. The Java code uses Spring Data JPA for simple CRUD, and **native SQL** for spatial, window-function and upsert queries.

## Options considered

| Option | Pros | Cons |
| --- | --- | --- |
| **PostgreSQL + PostGIS (chosen)** | Spatial indexes (GiST), KNN, joins, window functions, partitioning, `ON CONFLICT` upserts; portable; cheap on RDS | One instance to run; no serverless scale-to-zero at this size |
| DynamoDB | Serverless; pay per request | No spatial queries or joins; geohash workarounds; doesn't demonstrate SQL |
| Aurora Serverless v2 | Scales down | Minimum capacity costs more than `db.t4g.micro` for a demo |
| Timestream for counts | Purpose-built time series | Another service; extra cost; 48 h of counts fits easily in partitioned PostgreSQL |

## Consequences

- **Good:**
  - Shows the SQL skills the role needs: indexing, `EXPLAIN ANALYZE`, partitioning, window functions, upserts and locking.
  - Every query is portable to self-hosted environments.
- **Bad:**
  - The single-AZ RDS instance isn't highly available. That's acceptable for a demo, and the deployment document describes the HA alternative (Multi-AZ).
  - Hot counts must be pruned. Dropping daily partitions keeps that cheap.

## Revisit when

- History in PostgreSQL grows beyond days. Historical queries already go to Athena.
- Write rates exceed a single small instance.
