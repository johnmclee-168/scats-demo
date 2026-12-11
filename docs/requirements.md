# Requirements

> John Lee SCATS Demo is a personal learning project using synthetic data. It is not affiliated with, endorsed by or connected to Transport for NSW. SCATS is a product of Transport for NSW.

## Purpose

Build a small, end-to-end signal-data platform modelled on public SCATS concepts. It demonstrates:
- streaming and data-pipeline skills (Kafka, Kinesis, Glue, Athena, PySpark);
- geospatial integration (ArcGIS, PostGIS);
- Java Spring Boot APIs with SQL;
- the engineering habits expected of a senior engineer: specification, decision records, testing, resilience, security, cost control and accessibility.

The end goal is a short-lived demonstration environment in AWS (`ap-southeast-2`).

## Users

| User | Needs |
| --- | --- |
| **Viewer** | See sites on a map or in a table, their operating mode, alerts and traffic metrics. Read only. |
| **Operator** | Everything a viewer can do, plus add notes to a site. |
| **Admin** | Everything an operator can do, plus manage sites (create, update). |
| **Presenter** (John) | Run the drills and walk through the demo in about 10 minutes. |

## Functional requirements

| ID | Requirement |
| --- | --- |
| FR-01 | A **simulator** generates synthetic traffic for 3 regions × ~40 sites × 4–8 detectors: `DetectorCount` every 1 minute per detector, `CycleReport` per cycle, `Heartbeat` every 5 s per site, and `ControllerEvent` on changes. It also writes one **daily CSV file per region**. Runs are repeatable from a seed and a scenario (`normal`, `link-loss`, `duplicates`, `late`, `stuck-detector`, `bad-csv`). |
| FR-02 | The platform keeps the **live status** of each site. If no heartbeat arrives from a region for 30 s, its sites switch to `FLEXILINK` and alerts open. When heartbeats resume, the sites return to `MASTERLINK` and the alerts close with a duration. |
| FR-03 | The platform computes **1- and 15-minute aggregates** per detector (volume, occupancy), a **degree of saturation (DS)** estimate per strategic detector, and a **faulty-detector score** (stuck or dead detectors). |
| FR-04 | A **Site API** lists sites in a bounding box, finds the nearest sites, and returns site detail, live status, region health, recent detector counts (48 h), open alerts and site notes. |
| FR-05 | When a site is created, its **local government area (LGA)** is filled in from a public ArcGIS feature service. An ArcGIS outage never blocks the write; enrichment is retried later. |
| FR-06 | A **web UI** shows sites on an ArcGIS map, coloured by mode **and** labelled with text, with clustering at low zoom. An **equivalent table view** and an alerts panel are available. |
| FR-07 | Events are **streamed to the data lake**: Kafka → bridge → Kinesis → Firehose → S3 `raw/`. |
| FR-08 | A **Glue PySpark job** validates, deduplicates and normalises raw events and daily files into curated **Iceberg** tables. Bad rows go to `quarantine/`, and data-quality results are recorded. |
| FR-09 | The platform **reconciles** stream totals against daily-file totals per site per day and reports mismatches. |
| FR-10 | An **Insights API** answers historical questions by running **fixed, parameterised Athena query templates** asynchronously (start → poll → result). |
| FR-11 | All APIs are secured with **OAuth 2.0 / OIDC**, with scopes `sites:read`, `insights:read`, `notes:write`, `priority:write` and roles viewer, operator, admin. |
| FR-12 | Three **drills** can be run on demand: region link loss, replay of 2 hours of events, and bad data. |
| FR-13 | The whole stack can be **deployed to AWS** with `scripts/demo-up` and removed with `scripts/demo-down`. |
| FR-14 *(optional)* | A GraphQL endpoint for corridors, with the N+1 problem shown and then fixed with batching. |
| FR-16 | **Operator functions in the web UI:** filter the map and table to degraded sites (or one mode); region health (link state, heartbeat age, sites per mode, open alerts); site details (approaches, detectors, 48 h counts chart with a text equivalent); operator notes (add and list, idempotent); **acknowledge an alert** with an optional comment (role operator + scope `notes:write`, first acknowledgement wins, audited; it does not close the alert). |
| FR-15 *(optional)* | "Ask the data": a natural-language question selects one of the existing query templates (Bedrock). It never writes free SQL. |

## Non-functional requirements

| ID | Requirement |
| --- | --- |
| NFR-01 | **Freshness:** a status change is visible in the UI within **60 s** of the event. |
| NFR-02 | **Latency:** Site API p95 under **200 ms** at demo load. |
| NFR-03 | **Lake freshness:** curated data is available after the next Glue run (manually triggered in AWS, for cost). |
| NFR-04 | **Correctness:** no double counting under duplicates or replay. A late event never overwrites newer status. Bad rows are quarantined, never silently dropped. |
| NFR-05 | **Security:** OIDC on every API; least-privilege IAM; HTTPS only; encryption at rest with AWS-managed keys; no secrets in git; write endpoints audited. |
| NFR-06 | **Accessibility:** WCAG 2.2 AA. The map is never the only way to get information. |
| NFR-07 | **Cost:** total AWS spend under **USD $100** for the whole project; the `demo` environment under **USD $0.20 an hour** while up; nothing billable left after `demo-down`. |
| NFR-08 | **Region:** all regional AWS resources in `ap-southeast-2` (Sydney). |
| NFR-09 | **Testability:** each module is unit tested on its own (≥ 80% lines, ≥ 90% for domain packages; each suite under 60 s) and has its own CI workflow. |
| NFR-10 | **Portability:** the field side (simulator, Kafka, status processor, bridge) runs anywhere Docker runs. Only the data lake is AWS-specific. |
| NFR-11 | **Observability:** metrics and alarms for API p95 and errors, heartbeat age, Kafka consumer lag, Kinesis iterator age, Firehose failures, Glue job failures and Athena bytes scanned. |
| NFR-12 | **Degradation:** if the cloud side is down, the field side keeps running and catches up afterwards; if ArcGIS is down, writes still succeed. |

## Out of scope

- Real SCATS protocols (ITS Port), algorithms (TRAFF), configuration (personalities, NGEN) or any TfNSW-internal information.
- Real signal control. No endpoint affects anything outside this demo.
- Real or personal data. All traffic is synthetic.
- Production-grade high availability, multi-tenancy and disaster recovery. These are discussed in the ADRs, not built.
