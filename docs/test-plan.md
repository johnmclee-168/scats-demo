# Test Plan

> John Lee SCATS Demo is a personal learning project using synthetic data. It is not affiliated with, endorsed by or connected to Transport for NSW. SCATS is a product of Transport for NSW.

Requirements: [requirements.md](requirements.md). The rules behind this plan are in `CLAUDE.md` ("Unit testing per module", "End-to-end tests", "CI/CD per module").

## 1. Strategy: the test pyramid

| Level | What | Where it runs | Speed |
| --- | --- | --- | --- |
| **Unit** | Pure domain logic and each module's code with I/O faked behind interfaces. No Docker, network, AWS or database. | Locally per module; each module's CI workflow | < 60 s per module |
| **Integration** | One module against real dependencies: Testcontainers (PostgreSQL + PostGIS, Kafka), Kafka Streams `TopologyTestDriver`, the Glue Docker image | Locally per module; each module's CI workflow | Minutes |
| **Contract** | Avro backward compatibility against the last released schema; OpenAPI validation; the web client generated from the spec | Module CI (`unit-test` job) | Seconds |
| **End to end** | The whole system as a black box: APIs, Kafka topics, files, browser. Node.js + TypeScript (Vitest, Playwright). | `local` and `ui` on every PR; `cloud` and `demo` opt-in | Minutes (local), up to 15 min (cloud) |
| **Drills** | Repeatable resilience scenarios. Each drill script reuses its end-to-end scenario. | On demand, locally and in `demo` | Minutes |

## 2. Unit tests per module

| Module | Command | Key behaviours to cover | Coverage gate |
| --- | --- | --- | --- |
| `simulator` | `./gradlew :simulator:test` | Same seed gives the same events; daily profile; every chaos switch; daily CSV format | 80% lines |
| `status-processor` | `./gradlew :status-processor:test` | 1- and 15-minute windows; DS; link-loss after 30 s with an injected clock; recovery; faulty-detector rules; dedupe; `eventTime` guard | 80% lines; 90% in `domain` |
| `bridge` | `./gradlew :bridge:test` | Batching up to 500 records; retrying only the failed records; backoff; offsets committed only after success; throttling | 80% lines |
| `site-api` | `./gradlew :site-api:test` | Validation; scope and role checks; problem details; idempotency key; optimistic locking; ArcGIS fallback and retry | 80% lines; 90% in `domain` |
| `insights-api` | `./gradlew :insights-api:test` | Template parameter validation (ranges, limits); no free SQL; query-status state machine | 80% lines; 90% in `domain` |
| `glue` | `pytest -m "not integration"` | Parsing; validation rules; dedupe; quarantine reasons; reconciliation maths | 80% lines |
| `web` | `npm test` | Map/table parity of the data; status text plus colour; alert announcements; API client errors; axe on components | 80% lines |
| `e2e` helpers | `npm run test:unit` | `eventually`; `runId` fixtures; Avro encoding | 80% lines |
| Terraform modules | `terraform test` + `tflint` | Variable validation; Region precondition (`ap-southeast-2`); required tags | n/a |

Every domain rule in `CLAUDE.md` has at least one unit test named after it, and every bug fix starts with a failing test.

## 3. End-to-end scenario catalogue

| ID | Suite | Scenario | Requirements / drill |
| --- | --- | --- | --- |
| E2E-01 | local | No token → 401; `viewer` on `POST /sites/{id}/notes` → 403; `operator` → 201 | FR-11, NFR-05 |
| E2E-02 | local | `GET /sites?bbox=` returns only sites inside the box; `/sites/nearest` returns them in distance order | FR-04 |
| E2E-03 | local | `DetectorCount` events → the 1-minute aggregate appears via `GET /detectors/{id}/counts` within 60 s | FR-03, NFR-01 |
| E2E-04 | local | **Link-loss drill:** heartbeats stop → `FLEXILINK` and alerts open; resume → `MASTERLINK`, alerts closed with a duration | FR-02, FR-12, NFR-12 |
| E2E-05 | local | Duplicate `eventId` and an out-of-order older `eventTime` → counts unchanged, status not overwritten | NFR-04 |
| E2E-06 | local | Same `Idempotency-Key` twice → one note and one audit record; stale `If-Match` → 412 (missing → 428) | FR-11, NFR-04, NFR-05 |
| E2E-07 | local | ArcGIS stub down → site saved with `lga = null`, then filled when the stub recovers | FR-05, NFR-12 |
| E2E-08 | local | Invalid input → RFC 9457 problem details; unknown site → 404 | FR-04 |
| E2E-09 | ui | Map and table show the same sites and statuses; link-loss shown as text, not colour alone | FR-06, NFR-06 |
| E2E-10 | ui | Keyboard-only navigation; axe finds no serious or critical violations | NFR-06 |
| E2E-11 | cloud | Kafka → bridge → Kinesis → Firehose → object in S3 `raw/` under `dt=/hour=` | FR-07 |
| E2E-12 | cloud | Daily CSV in `landing/` → Glue run succeeds → template T3/T1 via the Insights API returns the expected totals | FR-08, FR-10 |
| E2E-13 | cloud | **Replay drill:** reset bridge offsets and re-send → Athena totals unchanged | FR-12, NFR-04 |
| E2E-14 | cloud | **Bad-data drill:** malformed rows and a stuck detector → quarantined rows, a failed DQ rule recorded, faulty-detector score shown by the API | FR-08, FR-03, FR-12 |
| E2E-15 | cloud | Stream vs file totals reconcile; an injected mismatch is reported | FR-09 |
| E2E-16 | local (optional) | GraphQL corridor query → DB call count constant as the site count grows | FR-14 |
| E2E-17 | demo | **Deployment smoke:** HTTPS via CloudFront; Cognito login; map and table show live sites; `/api/*` healthy; direct ALB access rejected | FR-13, NFR-05, NFR-08 |
| E2E-18 | demo | **Live drill on AWS:** link loss on the gateway → `FLEXILINK` in the demo UI within 60 s → recovery → counts in Athena after the next Glue run | FR-02, FR-12, FR-13, NFR-01 |
| E2E-19 | local | **Alert acknowledgement:** a controller FLASH opens a `MODE_CHANGE` alert; viewer 403, anonymous 401; operator acknowledges with a comment; a second acknowledgement (admin) returns the first unchanged and writes one audit record only; unknown id 404, bad id 400; MASTERLINK closes the alert and keeps the acknowledgement; notes carry the author name | FR-16, NFR-05 |
| E2E-20 | ui | **Operator functions:** degraded-only filter on map and table, region health row, site details (approaches, counts), add a note, acknowledge an alert; axe clean with the panels open; a viewer sees no write controls | FR-16, NFR-06 |

**Rules for all scenarios:**
- Black box only: database queries are read-only assertions.
- No fixed sleeps; use `eventually` with clear timeouts.
- Isolation through a unique `runId` prefix, and cleanup through the APIs.
- Real tokens: Keycloak locally, Cognito in `demo`.
- A header comment in each test stating what it proves and its ID from this table.

## 4. Requirements traceability

| Requirement | Unit / integration | End to end |
| --- | --- | --- |
| FR-01 Simulator | simulator unit (seed, scenarios, CSV) | E2E-03, E2E-04 (drives it) |
| FR-02 Live status, link loss | status-processor unit + `TopologyTestDriver` | E2E-04, E2E-18 |
| FR-03 Aggregates, DS, faulty score | status-processor unit | E2E-03, E2E-14 |
| FR-04 Site API | site-api unit + Testcontainers | E2E-02, E2E-08 |
| FR-05 ArcGIS enrichment | site-api unit (fallback, retry) | E2E-07 |
| FR-06 Map + table UI | web unit | E2E-09 |
| FR-07 Stream to lake | bridge unit | E2E-11 |
| FR-08 Glue ETL + DQ | glue unit + Glue Docker integration | E2E-12, E2E-14 |
| FR-09 Reconciliation | glue unit (maths) | E2E-15 |
| FR-10 Insights API | insights-api unit | E2E-12 |
| FR-11 Auth | site-api / insights-api unit (scopes) | E2E-01, E2E-06 |
| FR-12 Drills | — | E2E-04, E2E-13, E2E-14, E2E-18 |
| FR-13 AWS deployment | Terraform tests | E2E-17, E2E-18 |
| FR-16 Operator functions | site-api unit + integration (acknowledgement, audit), web unit (panels, filter, roles) | E2E-19, E2E-20 |
| NFR-01 Freshness 60 s | — | E2E-03, E2E-18 |
| NFR-02 p95 < 200 ms | — | `npm run test:perf` (tests/perf): p95 14.9 ms, p99 19.4 ms, 10 users, locally on 2026-12-10 |
| NFR-04 Correctness | status-processor, glue unit | E2E-05, E2E-06, E2E-13 |
| NFR-05 Security | unit (scopes) | E2E-01, E2E-17, E2E-19 |
| NFR-06 Accessibility | web unit (axe on components) | E2E-09, E2E-10, E2E-20 |
| NFR-07 Cost | — | Spend log in `deployment.md`; `demo-down` resource check |
| NFR-08 Region | Terraform Region precondition test | E2E-17 |
| NFR-09 Testability | coverage gates in CI | — |
| NFR-12 Degradation | site-api unit (ArcGIS) | E2E-04, E2E-07 |

## 5. Environments and entry/exit criteria

| Environment | Used by | Entry | Exit |
| --- | --- | --- | --- |
| Developer laptop | unit, integration, `local`, `ui` | Docker running | All suites for the changed modules pass |
| GitHub Actions (PR) | per-module unit/integration; `e2e.yml` (`local` + `ui`) | PR opened | Required checks green |
| AWS `demo` | `cloud`, `demo` | The user approved `terraform apply`; budget alerts in place | Suites pass; spend logged; `demo-down` run |

A STAGE is **done** when:
- its modules meet their coverage gates in their own CI workflows;
- its end-to-end scenarios pass;
- its demo step has been run;
- the README status table is updated.
