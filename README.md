# John Lee SCATS Demo

> **Disclaimer:** John Lee SCATS Demo is a personal learning project using synthetic data. It is not affiliated with, endorsed by or connected to Transport for NSW. SCATS is a product of Transport for NSW.

A small signal-data platform modelled on the public SCATS Evolution material. A simulator produces detector counts and controller events, which flow through Kafka, Kinesis, Glue and Athena. Java Spring Boot APIs and an ArcGIS map serve the results. The project's end goal is a short-lived demonstration environment in AWS (`ap-southeast-2`).

Project rules for contributors and coding agents are in [CLAUDE.md](CLAUDE.md).

## Documents

| Document | Contents |
| --- | --- |
| [Requirements](docs/requirements.md) | Users, FR-01..FR-15, NFR-01..NFR-12, out of scope |
| [Architecture](docs/architecture.md) | Context and container diagrams, key flows, cross-cutting concerns |
| [Data model](docs/data-model.md) | PostgreSQL + PostGIS schema, Avro events, Kafka topics, lake zones, Iceberg tables, DQ rules, query templates |
| [Test plan](docs/test-plan.md) | Test pyramid, per-module unit tests, E2E-01..E2E-18, traceability |
| [Deployment](docs/deployment.md) · [Demo script](docs/demo-script.md) | AWS demo architecture, cost, demo-up/down, CI/CD, 10-minute walkthrough |
| [Threat model](docs/threat-model.md) · [Runbook](docs/runbook.md) · [Data sources](docs/data-sources.md) | Security review, operations, licences |
| [ADRs](docs/adr/) | 001 Kafka + Kinesis · 002 PostgreSQL + PostGIS · 003 Iceberg · 008 Idempotent consumers · 009 AWS demo hosting |

## Run locally

Prerequisites: JDK 21, Docker (Colima or Docker Desktop), Node.js 20+.

Quickest path: `./demo_local.sh` (build + start + URLs), `./demo_local.sh tour` (guided walkthrough with the link-loss drill), `./demo_local.sh down`.

While it runs, `./demo_signal_injection.sh [seconds] [region|all]` makes FLEXILINK, ISOLATED and FLASH appear for a set period (controller mode-change events through Kafka); each degraded site opens a `MODE_CHANGE` alert in the web alerts panel (FLASH critical, ISOLATED/FLEXILINK warning), and everything is restored to MASTERLINK at the end; `LINK_LOSS=R1` also drops a region's link (`LINK_LOST` alerts). Sites sit on real signalised intersections (OpenStreetMap, ODbL); all traffic is synthetic.

```bash
scripts/dev-env                      # creates .env with random local passwords (git-ignored)
eval "$(scripts/dev-env --exports)"  # JAVA_HOME / DOCKER_HOST for Colima, if present
./gradlew build                      # unit + integration tests, coverage gates
docker compose up -d --build         # local stack (after ./gradlew bootJar)
scripts/e2e-local                    # end-to-end suites against a fresh stack
scripts/drill-link-loss R02 60       # live drill: take region R02 offline for 60 s
git config core.hooksPath .githooks  # commit message rule (feature|chore|hotfix|fix)
```

| Service | URL |
| --- | --- |
| Web UI (sign in as viewer, operator or admin; passwords in .env) | http://localhost:5173 |
| site-api | http://localhost:8081 |
| insights-api | http://localhost:8082 |
| simulator | http://localhost:8083 |
| status-processor | http://localhost:8084 |
| Keycloak (local OIDC) | http://localhost:8180 |
| ArcGIS stub | http://localhost:8090 |
| Grafana (`--profile observability`) | http://localhost:3000 |

## Status

| STAGE | Status |
| --- | --- |
| spec | Done: documents written, awaiting review |
| setup | Done: Gradle build, events library, Docker Compose stack, Keycloak, e2e skeleton (E2E-00 smoke passes), per-module CI |
| site-api | Done: Flyway schema + seed (120 sites, 720 detectors), PostGIS bbox/KNN, keyset paging, counts window function, idempotent notes, If-Match locking, ArcGIS enrichment with retry, OpenAPI contract test; 49 unit (100% lines) + 8 integration tests; E2E-01, 02, 06, 07, 08 pass |
| map-ui | Done: React + ArcGIS Maps SDK map (shape + colour + text per mode, clustering), equivalent accessible table, alerts with live announcements, OIDC PKCE login, runtime config.json, nginx image; 22 unit tests (100% lines); E2E-09 and E2E-10 (WCAG 2.2 AA axe scan, keyboard) pass |
| kafka-status | Done: simulator (deterministic traffic, chaos controls, daily files), Kafka Streams status processor (aggregates, DS, faulty detectors, link loss, DLQ), idempotent JDBC sink; unit + TopologyTestDriver + Testcontainers tests; E2E-03, 04, 05 and the E2E-09 link-loss check pass; live drill on R02 verified; Grafana consumer-lag dashboard |
| cloud-data | Done (local verification): bridge (at-least-once, Kafka Testcontainers test), Insights API (Athena + local engine), Glue curation (pure transforms, 99% coverage) with minute-table MERGE, Glue Schema Registry serde, Terraform (lake, stream, glue, athena, guardrails, bootstrap; `terraform test` passes). Cloud suite E2E-11..15 written and typechecked, **not run: no AWS apply yet** |
| harden | Done: CodeQL + dependency review, workflow audit (pins, concurrency, least privilege), schema-compatibility check, heartbeat-age metric, NFR-02 p95 14.9 ms locally, threat model (STRIDE + Essential Eight), runbook, post-incident note from the link-loss drill, data sources |
| adjust-test-data | Done (local): seeded sites on real signalised intersections (OpenStreetMap, ODbL), clusters show their worst mode, map right-click zoom menu, `MODE_CHANGE` alerts for degraded controller modes, `demo_local.sh` and `demo_signal_injection.sh` |
| more-webui-function | Done (local): degraded-only filter, region health, site details with 48 h counts, operator notes, alert acknowledgement (audited); E2E-19 and E2E-20 pass |
| deploy-demo | Implemented, **not applied**: Terraform for network, cicd, auth, apps, gateway, web, observability (all `terraform test` pass); `scripts/demo-up` / `demo-down`; per-module deploy scripts with rollback; deploy and e2e-cloud workflows; Cognito-backed demo suite (E2E-17, E2E-18). Waiting for approval to create AWS resources |
