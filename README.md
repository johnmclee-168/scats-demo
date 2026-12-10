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
| [Deployment (draft)](docs/deployment.md) | AWS demo architecture, sizes, cost estimate, lifecycle, spend log |
| [ADRs](docs/adr/) | 001 Kafka + Kinesis · 002 PostgreSQL + PostGIS · 003 Iceberg · 008 Idempotent consumers · 009 AWS demo hosting |

## Status

| STAGE | Status |
| --- | --- |
| spec | Done: documents written, awaiting review |
| setup | Not started |
| site-api | Not started |
| map-ui | Not started |
| kafka-status | Not started |
| cloud-data | Not started |
| harden | Not started |
| deploy-demo | Not started |
