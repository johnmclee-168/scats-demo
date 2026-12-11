# Architecture

> John Lee SCATS Demo is a personal learning project using synthetic data. It is not affiliated with, endorsed by or connected to Transport for NSW. SCATS is a product of Transport for NSW.

Requirements are in [requirements.md](requirements.md). Decisions are in [adr/](adr/). The AWS deployment is in [deployment.md](deployment.md).

## 1. System context

```mermaid
flowchart LR
  V[Viewer / Operator / Admin]
  P[Presenter]
  SYS[John Lee SCATS Demo]
  IDP[Identity provider\nKeycloak locally, Cognito in AWS]
  AGS[Public ArcGIS feature service\nLGA boundaries]
  AWS[AWS data services\nKinesis, Firehose, S3, Glue, Athena]

  V -->|browser, HTTPS| SYS
  P -->|drills, demo scripts| SYS
  SYS -->|validate tokens| IDP
  V -->|login| IDP
  SYS -->|spatial query| AGS
  SYS -->|stream, ETL, query| AWS
```

## 2. Containers

The system has two sides, mirroring how a self-hosted traffic system meets a cloud data platform:

- **Field side.** The simulator, Kafka, the status processor and the bridge. Runs anywhere Docker runs: a laptop, or one EC2 "region gateway" in AWS.
- **Cloud side.** The APIs, the UI, PostgreSQL and the AWS data lake.

```mermaid
flowchart LR
  subgraph Field[Field side - Docker]
    SIM[simulator\nJava CLI]
    K[(Kafka KRaft)]
    SP[status-processor\nJava, Kafka Streams]
    BR[bridge\nJava, Kafka to Kinesis]
  end

  subgraph Lake[AWS data lake]
    KDS[(Kinesis\n1 shard)]
    FH[Firehose]
    S3R[(S3 raw)]
    S3L[(S3 landing\ndaily CSV)]
    GJ[Glue PySpark job\nvalidate, dedupe, DQ]
    S3C[(S3 curated\nIceberg)]
    S3Q[(S3 quarantine)]
    GC[Glue Data Catalog]
    GSR[Glue Schema Registry]
    ATH[Athena]
  end

  subgraph Apps[APIs and UI]
    PG[(PostgreSQL + PostGIS)]
    SA[site-api\nSpring Boot]
    IA[insights-api\nSpring Boot]
    WEB[web\nReact + ArcGIS]
  end

  AGS[ArcGIS feature service]

  SIM -->|Avro events\nkey siteId| K
  SIM -->|daily CSV| S3L
  K --> SP
  SP -->|status, aggregates, alerts| PG
  K --> BR -->|PutRecords| KDS --> FH --> S3R
  SIM -. schemas .- GSR
  S3R --> GJ
  S3L --> GJ
  GJ --> S3C
  GJ --> S3Q
  S3C --> GC --> ATH
  SA --> PG
  SA -->|LGA lookup| AGS
  IA --> PG
  IA -->|query templates| ATH
  WEB --> SA
  WEB --> IA
  WEB -->|basemap, boundaries| AGS
```

### Responsibilities

| Container | Responsibility | Owns |
| --- | --- | --- |
| `simulator` | Generates synthetic events and daily files for a seed and scenario; chaos switches | Nothing persistent |
| Kafka | Ordered (per site), replayable event bus near the field | Topics (7-day retention) |
| `status-processor` | Aggregates, DS, link-loss detection, faulty-detector score, alerts; idempotent, guarded upserts | `site_status`, `detector_count`, `alert`, `processed_event` |
| `bridge` | Forwards events to Kinesis at least once; commits offsets only after success | Its consumer-group offsets |
| Kinesis + Firehose | Cloud ingest; buffered delivery to S3 `raw/` | Stream (24 h retention) |
| Glue job | Raw and daily files → validated, deduplicated Iceberg tables; DQ; reconciliation | `curated/`, `quarantine/`, DQ results |
| Athena | SQL over curated tables, inside a workgroup with a scan limit | Query results (7-day lifecycle) |
| `site-api` | Sites, status, alerts, counts, notes; ArcGIS enrichment | `region`, `site`, `approach`, `detector`, `site_note` |
| `insights-api` | Async query templates over Athena; recent metrics from PostgreSQL | Query-execution records |
| `web` | Map and accessible table view, alerts panel | Nothing persistent |

## 3. Key flows

### 3.1 Detector count to the map (FR-02, FR-03, NFR-01)

```mermaid
sequenceDiagram
  participant SIM as simulator
  participant K as Kafka
  participant SP as status-processor
  participant PG as PostgreSQL
  participant SA as site-api
  participant UI as web
  SIM->>K: DetectorCount, key siteId
  K->>SP: consume
  SP->>SP: dedupe on eventId, window 1 min and 15 min
  SP->>PG: upsert aggregate, guarded by eventTime
  UI->>SA: GET /v1/sites?bbox=...
  SA->>PG: PostGIS envelope query
  SA-->>UI: sites with mode and alerts
```

### 3.2 Region link loss and recovery (FR-02, FR-12, NFR-12)

```mermaid
sequenceDiagram
  participant SIM as simulator, region 2
  participant K as Kafka
  participant SP as status-processor
  participant PG as PostgreSQL
  participant UI as web
  SIM--xK: heartbeats stop
  SP->>SP: punctuator: last heartbeat older than 30 s
  SP->>PG: region 2 LINK_LOST, sites FLEXILINK, open alerts
  UI->>UI: amber marker plus text FLEXILINK, alert announced
  SIM->>K: heartbeats resume, buffered events arrive late
  SP->>PG: sites MASTERLINK, close alerts with duration
  SP->>PG: late counts merged, status not overwritten by older events
```

### 3.3 Stream and batch into the lake (FR-07, FR-08, FR-09)

```mermaid
sequenceDiagram
  participant K as Kafka
  participant BR as bridge
  participant KDS as Kinesis
  participant FH as Firehose
  participant S3 as S3
  participant G as Glue job
  participant ATH as Athena
  K->>BR: poll batch
  BR->>KDS: PutRecords, up to 500
  KDS-->>BR: partial failures
  BR->>KDS: retry failed records only
  BR->>K: commit offsets after success
  KDS->>FH: records
  FH->>S3: raw/dt=.../hour=... after 60 s or 5 MB
  G->>S3: read new raw objects via bookmark, read landing CSV
  G->>G: validate, dedupe on eventId, quarantine bad rows
  G->>S3: Iceberg MERGE into curated, DQ results, reconciliation
  ATH->>S3: query curated with partition pruning
```

### 3.4 Historical insight (FR-10)

```mermaid
sequenceDiagram
  participant UI as web
  participant IA as insights-api
  participant ATH as Athena
  UI->>IA: POST /v1/insights/queries, template and parameters
  IA->>IA: validate parameters against the template
  IA->>ATH: StartQueryExecution in the scan-limited workgroup
  IA-->>UI: 202 with queryId
  loop until done
    UI->>IA: GET /v1/insights/queries/queryId
    IA->>ATH: GetQueryExecution
  end
  IA-->>UI: rows
```

## 4. Cross-cutting concerns

| Concern | Approach |
| --- | --- |
| **Delivery semantics** | At least once between systems; idempotent consumers deduplicate on `eventId`; status upserts are guarded by `eventTime` (ADR-008). |
| **Ordering** | Kafka partition key `siteId`. Kinesis partition key `siteId`. |
| **Schemas** | Avro `.avsc` files in `schemas/avro/` are the single source of truth. `SERDE_MODE=local` locally; Glue Schema Registry in AWS with backward compatibility. |
| **Security** | OIDC resource servers; scopes per endpoint; one IAM role per service; HTTPS; audit records for writes. Threat model in `threat-model.md` (STAGE harden). |
| **Errors** | RFC 9457 problem details from the APIs; a dead-letter topic for unparseable events; quarantine in the lake. |
| **Time** | All times UTC (ISO 8601). Services use an injected `Clock`. |
| **Observability** | OpenTelemetry and Micrometer; metrics listed in NFR-11. |
| **Degradation** | Field side independent of the cloud; ArcGIS enrichment is asynchronous with retry; the UI shows degraded states as text. |
| **Accessibility** | Map plus an equivalent table; status never shown by colour alone. |

## 5. Deployment views

| View | Field side | Cloud side |
| --- | --- | --- |
| **Local** | Docker Compose on the laptop | Docker Compose (PostgreSQL + PostGIS, Keycloak, the APIs, web dev server); LocalStack for S3 and Kinesis where useful |
| **AWS `demo`** | One EC2 `t4g.small` region gateway running Docker Compose | CloudFront + S3 (web), ALB + ECS Fargate (APIs), RDS PostgreSQL, Cognito, Kinesis, Firehose, Glue, Athena. See [deployment.md](deployment.md). |
