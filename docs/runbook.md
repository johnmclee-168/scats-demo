# Runbook

> John Lee SCATS Demo is a personal learning project using synthetic data. It is not affiliated with, endorsed by or connected to Transport for NSW. SCATS is a product of Transport for NSW.

First look at the **Grafana field-side dashboard** locally (`docker compose --profile observability up -d`, http://localhost:3000) or the **CloudWatch dashboard** in AWS. Every alarm below maps to one section.

## 1. Sites show FLEXILINK / region LINK_LOST

| Check | How |
| --- | --- |
| Is the field side producing heartbeats? | `curl localhost:8083/control/state` (local) or SSM: `curl localhost:8083/control/state` on the gateway. `linkLost` lists drilled regions. |
| Is the status processor healthy? | `curl localhost:8084/actuator/health/readiness` → `kafkaStreams.state` RUNNING |
| Heartbeat age | Metric `scats_status_heartbeat_age_max_seconds` (> 30 s means sites are about to fall back) |

Fix: if a drill is running, wait for its window or `POST /control/link-restore?regionId=R02`. If the processor is down, restart it; state stores restore from changelog topics and sites recover on the next heartbeat.

## 2. Kafka consumer lag growing

`kafka_consumer_fetch_manager_records_lag_max` for `status-processor` or `bridge`. Causes: database slow (check RDS CPU/connections), Kinesis throttling (bridge logs "records failed ... retrying"), or a crashed consumer. Lag drains automatically once the cause is fixed; nothing is lost (offsets commit only after success).

## 3. Kinesis iterator age / Firehose delivery failures

- Iterator age rising: Firehose is behind; check Firehose `DeliveryToS3.Success` and the `errors/` prefix in the lake.
- Firehose failures: usually IAM or bucket policy changes; objects land in `errors/` and can be re-driven.

## 4. Glue job failed

Open the run in the Glue console (logs in CloudWatch `/aws-glue/jobs`). Bookmarks are not advanced on failure, so the next run reprocesses the same objects; every write is a MERGE, so re-running is safe. Quarantined rows are in `quarantine/dt=…/run=…`.

## 5. Athena query failed with "bytes scanned exceeded"

A template scanned more than 100 MB: a missing partition filter or an unusually large range. Narrow the date range; never raise the workgroup limit without a cost estimate.

## 6. API 5xx or slow

Check `http_server_requests_seconds` p95 (dashboard), RDS connections (Hikari pool 10 per site-api task), and recent deploys. Roll back by redeploying the previous image tag (CI keeps the last three in ECR).

## 7. ArcGIS LGA lookups failing

Sites are created with `lga = null` and retried every 10 s with back-off; writes are never blocked. Check the service URL (`ARCGIS_LGA_URL`) and its status; no action is needed for the API.

## 8. Cost alarm

Run `scripts/demo-down`, then check Cost Explorer by service. Expected cost is in docs/deployment.md; anything above it is a finding to record in the spend log.
