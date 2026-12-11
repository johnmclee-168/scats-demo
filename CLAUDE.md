# Project Rules
- Project: **John Lee SCATS Demo** (slug `scats-demo`), a small personal learning project modelled loosely on the *public* SCATS Evolution material
  (sites, detectors, regions, degree of saturation, fallback modes, daily region files).
- Purpose: close specific technology gaps (Kafka, Kinesis, Glue, Athena, PySpark, ArcGIS, Java Spring Boot, PostgreSQL/PostGIS, Terraform)
  and show senior-engineer habits (specs, ADRs, testing, resilience, security, cost, accessibility).
- **End goal: a working demonstration deployed to AWS.** It's a `demo` environment reachable at an HTTPS URL, with the live map, APIs, streaming path and data lake running, the drills runnable on demand, and the `cloud`/`demo` end-to-end suites passing against it. It can be stood up before a demo and torn down after. Every STAGE builds toward this; see "AWS demo deployment (end goal)".
- Source plan: `~/dev/job/applied/Transport-for-NSW_SCATS_Senior-Software-Engineer/claude/prep_gap1.md`.
  Always inspect it before starting a STAGE. If this file and the plan disagree, this file wins; record the deviation under "Decisions" below.
- Put the solution under `~/dev/tfNSW/scats-demo`. Git is already initialised (branch `main`, no commits yet, remote `origin` on GitHub).

# AWS account access (Agent Toolkit for AWS)
- Set up Agent Toolkit for AWS by following these instructions:
  https://raw.githubusercontent.com/aws/agent-toolkit-for-aws/refs/heads/main/setup-instructions/setup.md
- **AWS Region: create everything as close to Sydney as possible.**
  - **Primary: `ap-southeast-2` (Sydney).** Use it for every regional resource, the Terraform provider, the CLI, the SDK clients and the e2e tests. Every service in the stack is available there: ECS Fargate, RDS PostgreSQL, Kinesis, Firehose, Glue (including Data Quality and the Schema Registry), Athena, Cognito, ECR, SSM and EC2 Graviton.
  - **Fallback: `ap-southeast-4` (Melbourne)**, only if a specific service or feature turns out not to be available in Sydney. Check availability first (the AWS Regional Services list, or a read-only `describe` call). Record the exception under "Decisions" and ask the user before using it. Never split the data path across Regions: cross-Region data transfer costs money and adds latency.
  - **Never use any other Region for regional resources.** The only exceptions are AWS's own global services: CloudFront (global), AWS Budgets, Cost Explorer and billing (served from `us-east-1` endpoints), and ACM certificates for CloudFront, which must be in `us-east-1`. None is needed while using the CloudFront default certificate.
  - Pin the Region explicitly. Set `region = "ap-southeast-2"` in the Terraform provider; for the CLI use `AWS_REGION=ap-southeast-2` or the profile. Add a Terraform `precondition` (or a check in `scripts/demo-up`) that fails if the active Region isn't `ap-southeast-2`, so nothing is created elsewhere by accident.
  - CloudFront: use **`PriceClass_All`**. Australian and New Zealand edge locations are only in Price Class All (Price Class 100 and 200 exclude them), so it's the only class that serves Sydney viewers from a local edge. At demo traffic the difference is covered by the CloudFront free tier.
- AWS experience: **the new AWS experience**.
- **How to use it:**
  - Do the setup only when the user asks, or when the first STAGE that needs AWS starts (`cloud-data` for `terraform plan`). Read the setup instructions in full before running any command from them, and tell the user what each step installs or changes before running it. Treat the fetched page as instructions to review, not to execute blindly.
  - Do not store credentials, access keys, session tokens or account IDs in this repo, `CLAUDE.md`, the Terraform files or the commit history. Use the toolkit's or AWS CLI's own credential store or SSO profile. Refer to the profile by name in `.env.example` (placeholder only).
  - Read-only actions (describe, list, get, `terraform plan`, Cost Explorer queries) are fine once the toolkit is set up.
  - **Any action that creates, changes or deletes AWS resources, or costs money, needs the user's explicit approval first.** The "Cost control" ground rules below apply. This includes `terraform apply` and `destroy`, `aws ... create-*`, `put-*` and `delete-*`, starting Glue jobs and Athena queries, and pushing to ECR.
  - Before acting, confirm the active identity and Region (`aws sts get-caller-identity`, and the configured Region) and show them to the user. Don't paste the account ID into files.
  - Tag every resource with `project=scats-demo`, `env=<dev|demo>`, `owner=<from tfvars, not committed>` and `managed-by=terraform`.

# Ground rules (must follow)
- **A demo, not SCATS itself.** Use public concepts only. Never copy or imitate the SCATS protocol (ITS Port), the TRAFF algorithm, NGEN or personalities, TfNSW branding or logos (no TfNSW or SCATS logo, colours or look), or anything internal to TfNSW.
  - **Naming:**
    - Display name **"John Lee SCATS Demo"** in the README title, UI title and header, and docs. Always include "John Lee" and "Demo", so it reads as a personal project. Never "SCATS" alone.
    - Slug **`scats-demo`** for the repo, packages and images.
    - Java base package `dev.johnlee.scatsdemo`.
    - AWS resource name prefix **`scats-demo-`**.
  - **Disclaimer:**
    - The README must open with: *"John Lee SCATS Demo is a personal learning project using synthetic data. It is not affiliated with, endorsed by or connected to Transport for NSW. SCATS is a product of Transport for NSW."*
    - The UI footer shows a short version of the same text on every page.
- **Synthetic data only.** The simulator generates all traffic.
  - Optional public enrichment (the NSW Spatial Services ArcGIS boundaries, TfNSW Open Data traffic volumes) is allowed only after the licence is checked and recorded in `docs/data-sources.md`.
- **No secrets in git.** No keys, passwords, tokens, AWS account IDs, ArcGIS API keys or `.env` files.
  - Use `.env.example` and `.env.e2e.example` with placeholders, and `.gitignore` for `.env*` (except the `*.example` files), `*.tfstate*`, `.terraform/`, `*.pem`, `*-key.json`, `node_modules/`, `e2e/reports/`, `test-results/` and `playwright-report/`.
  - Run `git diff --cached` before each commit and check for secrets.
- **Cost control: use as little AWS credit as possible. The hard limit is USD $100 in total for the whole project** (all STAGEs, all demos, including mistakes). Treat it as a budget to protect, not a target.
  - **Local first.** Build and test everything locally (Docker Compose, Testcontainers, the Glue Docker image, LocalStack for S3 and Kinesis where it works). Use AWS only for what can't be shown locally: Glue jobs, Athena, Firehose, the deployed `demo`.
  - **Spend tracking:**
    - Keep a running spend log in `docs/deployment.md`: date, what ran, hours up, and the actual cost from Cost Explorer.
    - Before any action that costs money, state the estimated cost and the remaining credit, and get approval.
    - **Stop and ask the user when cumulative spend reaches USD $50, and again at $75.** At $90, do nothing further in AWS except teardown.
  - **AWS Budgets** (the first two budgets are free), created as the very first AWS resources:
    - a project budget of **USD $100** with alerts at 50%, 75% and 90% of actual spend, and 100% of forecast;
    - a **daily** budget of USD $5 that alerts while `demo` is up.
    - Optionally, a budget action that applies a deny policy to the deploy roles at 95%.
  - **Ephemeral only:** nothing billable stays up between sessions.
    - `scripts/demo-down` after every session; nothing left running overnight.
    - The `demo` stack is up only for build-and-verify sessions and the real demonstration. Target **under USD $0.20 an hour** while up.
    - Record the measured hourly cost in `docs/deployment.md`.
  - **Choose the cheapest option that still demonstrates the skill:**
    - Kafka in Docker on the gateway (local or a `t4g.small`); **never MSK**.
    - **No NAT gateway.** Use public subnets with tight security groups, plus the free S3 gateway endpoint.
    - **Kinesis provisioned with 1 shard,** not on-demand (on-demand has a per-stream hourly charge). Delete the stream at teardown.
    - Glue Spark jobs with the minimum workers (2 × G.1X), the **Flex** execution class where available, short timeouts (10 min), job bookmarks, and **manual or on-demand triggers only** (no hourly schedules in AWS).
    - Athena workgroup with a 100 MB bytes-scanned limit per query, partitioned Iceberg, and small synthetic data (days, not years).
    - RDS `db.t4g.micro`, single-AZ, 20 GB gp3, no Performance Insights, deleted at teardown (an optional final snapshot is fine).
    - Fargate at 0.25 vCPU / 0.5 GB, 1 task per service (2 only for the HA talking point, briefly), on Graviton (ARM64).
    - **AWS-managed KMS keys** (free), not customer-managed keys at USD $1 a month each.
    - **SSM Parameter Store SecureString** (free standard tier) for secrets, not Secrets Manager at USD $0.40 per secret per month.
    - CloudWatch: at most 3 dashboards (free tier), few custom metrics, log retention 3 days, and no Container Insights.
    - Avoid public IPv4 addresses where possible (each costs about USD $0.005 an hour). Use the fewest possible.
    - ECR: lifecycle policy keeping only the last 3 images per repository.
    - S3: lifecycle rules expiring `raw/`, `quarantine/` and Athena results after 7 days.
  - **Use the free tier where it applies** (CloudFront, Cognito, Lambda, S3 requests, the first budgets), and check the account's free-tier eligibility first.
  - **No surprises:**
    - never leave a Glue schedule, Kinesis stream, RDS instance, ALB, EC2 instance or Fargate service running after a session;
    - `scripts/demo-down` ends by listing every resource still tagged `project=scats-demo` and its likely cost, so the user can confirm it's clean.
  - **Never run `terraform apply` or `terraform destroy`, or create any AWS resource, without asking the user first.** `terraform plan` is fine.
  - The `demo` environment is ephemeral: stand it up with `scripts/demo-up` before a demonstration, and tear it down with `scripts/demo-down` afterwards. Keep only the Terraform state bucket, the S3 lake buckets (optional) and the ECR images between demos.
  - After a cloud session, remind the user to tear down compute and streams.
- **Honesty.** The README keeps a "Done / In progress / Not started" list per STAGE. Never mark a STAGE done unless it builds, its tests pass and its demo step was run.

# Stack
| Area | Choice |
| --- | --- |
| Language (APIs, simulator, stream processing, bridge) | Java 21, Spring Boot 3.x, Gradle (wrapper, multi-module, Kotlin DSL) |
| Operational DB | PostgreSQL 16 + PostGIS, migrations with Flyway; Spring Data JPA for CRUD, **native SQL** for spatial and analytic queries |
| Event bus | Apache Kafka (KRaft) in Docker; Kafka Streams for the status processor |
| Schemas | Avro, registered in the **AWS Glue Schema Registry** (backward compatibility) |
| Cloud ingest | Kinesis Data Streams (provisioned, 1 shard, for cost), then Firehose, then S3 `raw/` |
| ETL | AWS Glue (PySpark, Glue 4/5), job bookmarks, Glue Data Quality, Glue Data Catalog |
| Lake tables | Apache Iceberg on S3, queried with Athena |
| Map / GIS | ArcGIS Maps SDK for JavaScript (`@arcgis/core`), plus an ArcGIS feature service `/query` from the Java API |
| Web UI | React + TypeScript + Vite; accessible table view equal to the map (WCAG 2.2 AA) |
| Auth | OAuth 2.0 / OIDC: Keycloak locally, Cognito in AWS; Spring Security resource server; scopes `sites:read`, `insights:read`, `notes:write`, `priority:write` |
| Infrastructure | Terraform (S3 backend with locking), modules `network`, `stream`, `lake`, `glue`, `athena`, `apps`, `gateway`, `web`, `auth`, `observability`; envs `dev` and `demo`; Docker Compose for local and on the gateway |
| AWS Region | `ap-southeast-2` (Sydney), with `ap-southeast-4` (Melbourne) as an approved fallback only; global services excepted. Account access through Agent Toolkit for AWS (see "AWS account access") |
| AWS demo hosting | Web on S3 + CloudFront; APIs on ECS Fargate behind an ALB (CloudFront → ALB for `/api/*`); RDS PostgreSQL 16 + PostGIS; Cognito; ECR; the region gateway on one EC2 instance (`t4g.small`) running Kafka, simulator, status processor and bridge |
| Tests (unit / integration) | JUnit 5, Testcontainers (PostgreSQL/PostGIS, Kafka), Kafka Streams `TopologyTestDriver`, REST Assured, pytest for PySpark, Vitest + axe for the UI |
| **End-to-end tests** | **Node.js 20+ and TypeScript** in `e2e/`: Vitest for API and pipeline scenarios, **Playwright Test** for the browser, with `@axe-core/playwright`, `kafkajs`, `avsc`, `pg` and AWS SDK v3 clients (Kinesis, S3, Glue, Athena). See "End-to-end tests" below. |
| CI/CD | GitHub Actions, **one workflow per module** built from reusable workflows (`workflow_call`), path filters so only changed modules run, and AWS access through GitHub OIDC (no stored keys). See "CI/CD per module" below. |
| Coverage and quality | JaCoCo (Java), Vitest coverage (web, e2e helpers), pytest-cov (Glue), Checkstyle or Error Prone + Spotless, ESLint + Prettier, ruff, tflint |
| Observability | OpenTelemetry Java agent, Micrometer; CloudWatch in AWS, Grafana locally |

# Repository layout (target)
```
scats-demo/
  CLAUDE.md  README.md  .env.example  docker-compose.yml  settings.gradle.kts
  docs/          requirements.md, architecture.md (Mermaid), data-model.md, adr/ADR-00x-*.md,
                 test-plan.md, runbook.md, threat-model.md, data-sources.md, post-incident-template.md,
                 deployment.md (AWS demo architecture, demo-up/down, cost), demo-script.md (10-minute walkthrough)
  schemas/       avro/*.avsc
  simulator/     Java CLI: region simulator (events to Kafka, daily CSV per region)
  status-processor/  Java Kafka Streams app (aggregates, link-loss, faulty-detector score, upsert to PostgreSQL)
  bridge/        Java Kafka-to-Kinesis forwarder
  site-api/      Spring Boot: sites, status, alerts, notes (PostGIS, ArcGIS enrichment)
  insights-api/  Spring Boot: async Athena query templates, recent metrics from PostgreSQL, optional GraphQL
  glue/          PySpark jobs, DQ rulesets, local tests
  web/           React + ArcGIS UI
  e2e/           Node.js + TypeScript end-to-end tests (own package.json, tsconfig, vitest.config.ts, playwright.config.ts)
                 src/clients/ (api, auth, kafka, db, aws), src/support/ (eventually, fixtures, ids),
                 tests/local/*.e2e.ts, tests/cloud/*.e2e.ts, tests/ui/*.spec.ts, stubs/ (ArcGIS stub server)
  infra/         Terraform (modules + envs/dev, envs/demo, bootstrap/ for the state bucket)
  deploy/        gateway/ (docker-compose.gateway.yml, cloud-init), optional ansible/
  .github/workflows/  _java-module.yml, _node-module.yml, _glue-module.yml, _terraform-module.yml, _deploy-ecs.yml (reusable),
                      simulator.yml, status-processor.yml, bridge.yml, site-api.yml, insights-api.yml, glue.yml, web.yml,
                      infra.yml, e2e.yml (PR: local + ui), e2e-cloud.yml (manual), deploy-demo.yml (manual: whole stack)
  scripts/       drills (link-loss, replay, bad-data), demo-up, demo-down, e2e-local, local helpers
```

# Domain rules (from prep_gap1.md §2, §5)
- **Entities:** region, site (`geom` Point, SRID 4326), approach, detector (`is_strategic`), detector_count, site_status, alert, site_note, processed_event.
- **Events** (Avro; every event has `eventId` UUID, `siteId`, `regionId`, `eventTime` UTC, `producedAt`, `schemaVersion`):
  `DetectorCount`, `CycleReport`, `ControllerEvent`, `Heartbeat`.
- **Kafka:** the partition key is always `siteId`, for per-site ordering.
- **Operating modes:** `MASTERLINK`, `FLEXILINK`, `ISOLATED`, `FLASH`. No heartbeat from a region for 30 s sets its sites to `FLEXILINK` and opens alerts.
- **Delivery:** at-least-once between systems, with **idempotent consumers**.
  - Deduplicate on `eventId`.
  - Upserts to `site_status` are guarded by `eventTime`, so a late event never overwrites newer state.
  - The bridge commits Kafka offsets only after Kinesis accepts the record, and retries only the failed records of a `PutRecords` call.
- **Lake zones:** `landing/` (daily CSV), `raw/` (Firehose JSON, `dt=/hour=`), `quarantine/`, `curated/` (Iceberg, partitioned by `date`, `region`).
  Bad rows are quarantined, never silently dropped.
- **Insights API:** runs only **fixed, parameterised Athena query templates**. Never accept free SQL from a client or from an AI model.
- **Write endpoints** (`notes`, optional `priority-requests`): need a stronger scope, an idempotency key and an audit record, and must never touch anything real.
- **ArcGIS enrichment must not block writes.** If the feature service is down, save the site with `lga = null` and retry later.
- **UI:** status is shown by colour **plus** text or shape. Every map view has an equivalent table view. Keyboard navigation and visible focus; contrast ≥ 4.5:1.
- **Local serde mode:** for local runs and end-to-end tests, the Java services support `SERDE_MODE=local`. That means Avro with the schemas from `schemas/avro/` and no Glue Schema Registry, so the whole local stack runs without AWS. In AWS, `SERDE_MODE=glue` uses the Glue Schema Registry. The `.avsc` files are the single source of truth for both the Java services and the end-to-end tests.
- **Testability hooks:**
  - every service exposes `/actuator/health` (readiness) and Micrometer metrics;
  - the simulator accepts a seed and a scenario (`normal`, `link-loss`, `duplicates`, `late`, `stuck-detector`, `bad-csv`), so runs are repeatable;
  - the ArcGIS feature-service URL is configurable, so end-to-end tests can point it at a local stub.
  - No test-only endpoints in production profiles.

# End-to-end tests (Node.js + TypeScript)
- **Location and tooling:**
  - `e2e/` is a standalone Node.js 20+ TypeScript package (strict mode, ESM) with its own lockfile.
  - **Vitest** runs the API and pipeline suites; **Playwright Test** runs the UI suite.
  - Clients: `undici`/`fetch` (REST), `kafkajs` + `avsc` (produce and consume Avro events), `pg` (read-only DB assertions), `@aws-sdk/client-kinesis|s3|glue|athena` (cloud suite).
- **Treat the system as a black box.** Drive it only through its public interfaces: REST APIs, Kafka topics, files dropped in `landing/`, and the browser.
  - Database queries in tests are **read-only assertions**, never setup shortcuts.
  - Seed data goes in through the APIs or the simulator.
- **No fixed sleeps.** Use an `eventually(fn, { timeoutMs, intervalMs })` polling helper with clear timeouts (local ≤ 60 s, cloud ≤ 15 min for Glue).
- **Isolation.** Each run generates a unique `runId`, used as a prefix for the region, site and event IDs it creates, so tests can run against a shared stack and in parallel.
  - Clean up what the test created, through the APIs.
- **Auth.** Get real tokens: from Keycloak locally (client-credentials and password grants for the `viewer`, `operator` and `admin` test users in `docker/keycloak/realm.json`), and from **Cognito** against `demo` (the same three users, created by Terraform, with passwords read from SSM Parameter Store SecureString at run time). No auth bypass.
- **Targets.** `E2E_TARGET=local` (default) or `E2E_TARGET=demo`. The same API and UI scenarios run against both, with URLs and issuer from the environment. Against `demo`, the tests reach Kafka through the gateway only if the scenario needs it; otherwise they drive the system through the APIs.
- **Config** comes from environment variables (`E2E_SITE_API_URL`, `E2E_INSIGHTS_API_URL`, `E2E_KAFKA_BROKERS`, `E2E_DB_URL`, `E2E_OIDC_ISSUER`, `E2E_WEB_URL`, `E2E_AWS_REGION`, …), with `.env.e2e.example` holding placeholders. No secrets in git.
- **Suites and tags:**
  - `local`: runs against `docker compose` only. Required on every PR in CI.
  - `ui`: Playwright against `web/` plus the local stack. Required on every PR.
  - `cloud`: needs a deployed `demo` environment. **Opt-in only** (`E2E_CLOUD=1`). Never run it unless the user has approved the AWS environment. It must not create AWS resources itself; it uses what Terraform created.
  - `demo`: the post-deployment acceptance suite against the public `demo` URL. It covers E2E-17 and E2E-18, plus the `local` and `ui` scenarios re-run with `E2E_TARGET=demo`. Opt-in, like `cloud`.
- **Scripts in `e2e/package.json`:** `test:local`, `test:ui`, `test:cloud`, `test:demo`, `test:e2e` (local + ui), `typecheck`, `lint`. Plus a root helper `scripts/e2e-local` that starts `docker compose`, waits for health, runs `test:e2e`, and stops the stack.
- **Reports:** JUnit XML and the Playwright HTML report go to `e2e/reports/` (git-ignored) and are uploaded as CI artifacts. Playwright traces are kept on failure.
- **Every scenario has a header comment** stating what it proves and which requirement or drill it covers (link it to `docs/test-plan.md`).

**Scenario catalogue** (IDs used in `docs/test-plan.md` and the README status list):

| ID | Suite | Scenario | Proves |
| --- | --- | --- | --- |
| E2E-01 | local | No token → 401; `viewer` token on `POST /sites/{id}/notes` → 403; `operator` → 201 | OAuth 2.0 scopes and roles enforced end to end |
| E2E-02 | local | `GET /sites?bbox=` returns only the sites inside the box; `/sites/nearest` returns them in distance order | PostGIS queries through the API |
| E2E-03 | local | Produce `DetectorCount` events to Kafka → within 60 s, `GET /detectors/{id}/counts` shows the 1-minute aggregate with the expected volume | Kafka → status processor → PostgreSQL → API |
| E2E-04 | local | **Link-loss drill:** stop a region's `Heartbeat`s → sites become `FLEXILINK` and alerts open; resume → `MASTERLINK` and alerts close with a duration | Mission-critical fallback and recovery |
| E2E-05 | local | Send the same `eventId` twice, and send an older `eventTime` after a newer one → counts unchanged and status not overwritten | Idempotent consumers; late-event guard |
| E2E-06 | local | `POST /sites/{id}/notes` twice with the same `Idempotency-Key` → one note, one audit record; a stale `If-Match` version → 412 (missing `If-Match` → 428) | Safe writes, optimistic locking |
| E2E-07 | local | ArcGIS stub returns 500 → site created with `lga = null`, later filled when the stub recovers; stub healthy → LGA set | Dependency failure never blocks writes |
| E2E-08 | local | Invalid input → RFC 9457 problem details with field errors; unknown site → 404 | API contract |
| E2E-09 | ui | Map loads sites; switching to the table view shows the same sites and statuses; the link-loss state appears as text, not colour alone | UI matches the data; accessibility rule |
| E2E-10 | ui | Keyboard-only navigation through map controls, table and alert panel; **axe** finds no serious or critical violations | WCAG 2.2 AA |
| E2E-11 | cloud | Events produced to Kafka → bridge → Kinesis → Firehose → an object appears in S3 `raw/` under the expected `dt=/hour=` prefix | Streaming path to the lake |
| E2E-12 | cloud | Drop a daily CSV in `landing/` → Glue job run succeeds → an Athena query template via the Insights API returns the expected daily totals | Batch path, Glue, Athena, async query API |
| E2E-13 | cloud | **Replay drill:** reset the bridge offsets and re-send → Athena totals unchanged | No double counting |
| E2E-14 | cloud | **Bad-data drill:** malformed rows and a stuck detector → rows in `quarantine/`, a failed DQ rule recorded, the faulty-detector score shown by the API | Data quality and quarantine |
| E2E-15 | cloud | The stream totals and daily-file totals per site reconcile; an injected mismatch is reported | Reconciliation |
| E2E-16 | local (optional) | GraphQL `corridor { sites { detectors { latestCount } } }` → DB call count stays constant as the site count grows (read from the metrics endpoint) | N+1 fixed with `@BatchMapping` |
| E2E-17 | demo | **Deployment smoke:** the CloudFront URL serves the UI over HTTPS; Cognito login works; the map and table show live sites; `/api/*` health is green; the ALB rejects direct (non-CloudFront) requests | The AWS deployment works end to end and is locked down |
| E2E-18 | demo | **Live drill on AWS:** trigger the link-loss scenario on the gateway simulator → the demo UI shows `FLEXILINK` with alerts within 60 s → recovery → the counts from the period appear in Athena after the next Glue run | The full demo story works in the cloud, not just locally |
| E2E-19 | local | A controller FLASH opens a `MODE_CHANGE` alert; viewer → 403; operator acknowledges with a comment; a repeat returns the first acknowledgement and writes one audit record; MASTERLINK closes the alert, keeping the acknowledgement; notes carry the author name | Safe, audited operator writes |
| E2E-20 | ui | Operator: degraded-only filter (map + table), region health, site details with counts, add a note, acknowledge an alert, axe clean; viewer: no write controls | Operator functions in the UI (FR-16) |

# Unit testing per module (must follow)
- **Every module is well unit tested and testable on its own, locally, without the rest of the stack.** The modules are `simulator`, `status-processor`, `bridge`, `site-api`, `insights-api`, `glue`, `web`, `e2e` (its helpers) and each Terraform module.
- **Unit and integration tests are separate.**
  - **Unit tests** need no Docker, network, AWS or database. They run in seconds.
  - **Integration tests** (Testcontainers, LocalStack, a real PostGIS or Kafka) live in a separate source set or folder and run as their own task.
- **One command per module, runnable locally:**

| Module | Unit | Integration | Notes |
| --- | --- | --- | --- |
| Java modules | `./gradlew :<module>:test` | `./gradlew :<module>:integrationTest` | JUnit 5 + AssertJ + Mockito; `integrationTest` source set for Testcontainers |
| `status-processor` | `./gradlew :status-processor:test` | (as above) | Topology logic tested with `TopologyTestDriver` (no broker) |
| `bridge` | `./gradlew :bridge:test` | (as above) | The Kinesis client sits behind an interface. Unit tests cover partial `PutRecords` failures, retries and offset-commit ordering with a fake. |
| `glue` | `pytest -m "not integration"` | `pytest -m integration` (Glue Docker image) | Transform functions are pure and tested with small local Spark DataFrames |
| `web` | `npm test` (Vitest + Testing Library) | — | Components, hooks and the API client tested with MSW mocks; axe on components |
| `e2e` | `npm run test:unit` | — | Unit tests for helpers (`eventually`, id fixtures, Avro encoding) |
| Terraform modules | `terraform test` (plan-only with mock providers) + `tflint` | — | Variables validated; no apply in tests |

- **Design for unit testing:**
  - Keep domain logic pure: DS calculation, congestion index, faulty-detector rules, the late-event guard, the reconciliation maths, query-template parameter validation.
  - Push I/O (Kafka, Kinesis, JDBC, Athena, ArcGIS HTTP) behind small interfaces (ports), so it can be faked.
  - Use an injected `Clock`, never the system clock, so time-based rules (30 s link loss, windows) can be tested exactly.
- **Coverage gates**, enforced per module in its build and CI:
  - Java: JaCoCo ≥ 80% line coverage for each module; ≥ 90% for `domain` packages.
  - Web, e2e helpers and Glue: ≥ 80% lines.
  - Coverage is a floor, not the goal. Every rule in "Domain rules" has an explicit test named after the rule.
- **Test naming:** `methodOrBehaviour_condition_expectedResult` (Java), and `describe/it` sentences (TypeScript and pytest). One behaviour per test.
- **Bugs:** every bug fix starts with a failing unit test that reproduces it.
- **Speed:** each module's unit suite should finish in under 60 s locally. Slow tests move to `integrationTest`.
- **Optional:** mutation testing with PIT on `domain` packages for `status-processor` and `site-api`, to show test quality, not just coverage.

# CI/CD per module (GitHub Actions)
- **Each deployable module builds, tests and deploys in its own workflow and jobs**, so one module can be released without the others.
  - Workflows are thin callers of **reusable workflows** (`_java-module.yml`, `_node-module.yml`, `_glue-module.yml`, `_terraform-module.yml`, `_deploy-ecs.yml`) with `workflow_call` inputs (module name, path, image name, deploy target).
- **Triggers:** `on.push` to **any branch** and `on.pull_request` (the pull-request run is skipped for same-repository branches, which the push already covered; fork PRs run), with **`paths` filters** for the module's folder, plus its shared inputs:
  - `schemas/avro/**` triggers simulator, status-processor, bridge, glue and e2e;
  - the OpenAPI spec triggers site-api, insights-api, web and e2e;
  - `gradle/**` and the root build files trigger all Java modules.
  - `workflow_dispatch` lets you run any module by hand.
- **Jobs per module, in order:**
  1. `lint` (formatter check, static analysis);
  2. `unit-test` (with the coverage gate, and JUnit or coverage reports uploaded as artifacts);
  3. `integration-test` (Testcontainers on the runner);
  4. `build` (image or artefact tagged with the git SHA);
  5. `deploy-demo`: after a push to any branch or a manual run (never on pull requests), only while `DEMO_ENABLED=true`, it **waits for manual approval** in the GitHub `demo` environment, then publishes (image to ECR, or artefact to S3) and deploys that module.

  A job never runs if the one before it failed.
- **How each module deploys independently:**

| Module | Artefact | Deploy job |
| --- | --- | --- |
| `site-api`, `insights-api` | Container image in ECR | Register a new ECS task definition with the SHA tag and update that service only. Wait for steady state, check the health endpoint, and roll back to the previous task definition on failure. |
| `status-processor`, `bridge`, `simulator` | Container image in ECR | SSM Run Command on the gateway EC2: pull the new tag and restart **only that container** (`docker compose up -d <service>`). Check its health; roll back to the previous tag on failure. |
| `web` | Static build | `aws s3 sync` to the web bucket, then a CloudFront invalidation of `index.html` only (hashed assets are immutable) |
| `glue` | PySpark scripts and DQ rulesets | Upload to the S3 scripts prefix under the SHA, then update the Glue job's script location. Run a smoke job on a small sample. |
| `infra` (each component) | Terraform plan | `plan` is posted on the PR. `apply` runs only from `main` after manual approval, **per component**. |

- **Terraform state is split per component** (`network`, `stream`, `lake`, `glue`, `athena`, `apps`, `gateway`, `web`, `auth`, `observability`), each with its own state key. That way infrastructure for one module can be planned and applied without touching the rest. Components share outputs through SSM parameters or `terraform_remote_state`, never by hard-coding.
- **Safety:**
  - a `concurrency` group per module and environment, so two deploys of the same module never overlap;
  - `permissions` are least privilege per job (`id-token: write` only where AWS access is needed);
  - each module has its own OIDC deploy role, scoped to that module's resources;
  - third-party actions are pinned to a commit SHA.
- **Contracts between modules:**
  - **Schemas:** a module that produces or consumes events runs a schema-compatibility check (backward compatible against the last released `.avsc`) in its `unit-test` job.
  - **REST:** the API modules validate their OpenAPI spec, and `web` builds against the generated client.
  - This lets modules release independently without breaking each other.
- **Whole-stack workflows still exist:**
  - `deploy-demo.yml` (manual) calls the per-module deploy workflows in dependency order: infra → apps → gateway services → glue → web. It then runs `test:demo`. It's for standing the demo up from scratch.
  - `e2e.yml` runs the `local` and `ui` suites on every PR, whichever modules changed.
- **Local parity:** every CI step is a script or a Gradle/npm/pytest task that can also run locally (for example `scripts/ci/<module>.sh`). Optionally verify workflows with `act`. No logic lives only in workflow YAML.

# AWS demo deployment (end goal)
**Target architecture** (detailed in `docs/deployment.md`, decided in ADR-004, ADR-005, ADR-006 and ADR-009):

```mermaid
flowchart LR
  U[Browser] -->|HTTPS| CF[CloudFront]
  CF -->|static| S3W[(S3 web bucket, OAC)]
  CF -->|/api/*, origin header| ALB[ALB]
  ALB --> SA[site-api, ECS Fargate]
  ALB --> IA[insights-api, ECS Fargate]
  SA & IA --> RDS[(RDS PostgreSQL + PostGIS)]
  IA --> ATH[Athena]
  U -->|login| COG[Cognito]
  subgraph GW[Region gateway EC2, Docker Compose]
    SIM[simulator] --> K[(Kafka)]
    K --> SP[status-processor]
    K --> BR[bridge]
  end
  SP --> RDS
  BR --> KDS[Kinesis] --> FH[Firehose] --> S3L[(S3 lake)]
  S3L --> GL[Glue jobs] --> S3L
  ATH --> S3L
```

**Rules:**
- **One command each way:** `scripts/demo-up` runs `terraform apply` for `envs/demo` (after asking the user), pushes the images to ECR, deploys the ECS services, uploads the web build, seeds the sites, starts the gateway and prints the URL. `scripts/demo-down` destroys everything except the state bucket, ECR and (optionally) the lake data. Both are idempotent and safe to re-run.
- **Images:** built once in CI, tagged with the git SHA, pushed to ECR, and promoted unchanged. Never build differently for `demo`.
- **Configuration:** comes from environment variables and SSM Parameter Store. Secrets (the DB password, test-user passwords, an ArcGIS key if one is used) live in SSM Parameter Store as SecureString (free tier, instead of Secrets Manager, for cost). They are created by Terraform with random values, and are never output in plain text or committed.
- **Network and security:**
  - HTTPS only, using the CloudFront default certificate unless the user supplies a domain.
  - The ALB accepts traffic only from the CloudFront managed prefix list, plus a secret origin header.
  - RDS is in private subnets, reachable only from the ECS tasks and the gateway security group.
  - The gateway has no inbound SSH; access is through SSM Session Manager.
  - IAM has one least-privilege role per service. S3, Kinesis and RDS are encrypted with **AWS-managed** KMS keys (no customer-managed keys, for cost).
- **Deploy pipeline:** modules deploy independently through their own workflows (see "CI/CD per module").
  - `.github/workflows/deploy-demo.yml` is triggered manually (from any branch), needs approval in the GitHub `demo` environment, and orchestrates those per-module deploys in dependency order.
  - It assumes the deploy roles through GitHub OIDC, applies Terraform per component (with each plan shown), deploys, and then runs `test:demo`.
  - A failed `test:demo` marks the deployment failed and prints the rollback step: redeploy the previous image tag of the module that changed.
- **Observability in AWS:** CloudWatch dashboards and alarms for API p95 and errors, gateway heartbeat age, Kafka consumer lag (published by the gateway as custom metrics), Kinesis iterator age, Firehose delivery failures, Glue job failures and Athena bytes scanned.
- **Cost:** `docs/deployment.md` records the estimated cost per hour of the `demo` environment, the actual cost after each session (from Cost Explorer), and the **running total against the USD $100 project limit**. Target: under USD $0.20 an hour while up, near zero while down. See the "Cost control" ground rules.
- **Demo script:** `docs/demo-script.md` is a 10-minute walkthrough for the interview:
  1. the architecture diagram;
  2. the live map and table;
  3. the link-loss drill live;
  4. an Athena insight through the API;
  5. the replay with no double counting;
  6. the CI pipeline and the test reports;
  7. the cost and teardown.

  Include a fallback plan (recorded screenshots or a short video) in case the network fails during the interview.

# Steps
- Work in milestones per STAGE: plan/docs → scaffold → logic/API → test → demo step → README status update.
- Build checks after major changes, before saying a change is finished:
  - **First, the unit tests of each module that changed** (see "Unit testing per module"), with its coverage gate. Then the broader checks below.
  - Java: `./gradlew build` (compiles, runs unit and Testcontainers tests).
  - Web: `npm run typecheck && npm run lint && npm test && npm run build` in `web/`.
  - Glue: `pytest` in `glue/`.
  - Infra: `terraform fmt -check && terraform validate` (and `terraform plan` only when AWS credentials are present and the user agrees).
  - End to end: `npm run typecheck && npm run lint` in `e2e/` after any e2e change. Run `scripts/e2e-local` before finishing a STAGE that changes behaviour covered by a `local` or `ui` scenario.
  - Run only the checks that apply to the modules changed.
- **Definition of done for a STAGE:** its build checks pass, **every module it adds or changes has unit tests that meet the coverage gate and run in that module's own CI workflow**, **its end-to-end scenarios (see each STAGE) pass**, its demo step was run, and the README status list and `docs/test-plan.md` are updated.
- Commit rule: commit messages must start with `feature`, `chore`, `hotfix` or `fix` (for example `feature(site-api): add bbox query with GiST index`).
  - Enforce it with a git `commit-msg` hook: husky in the root `package.json`, or `.githooks/commit-msg` with `git config core.hooksPath .githooks`. Set this up in STAGE setup.
  - End commit messages with the Co-Authored-By trailer given by the harness.
- **One branch per STAGE. Every STAGE is committed on its own branch, never mixed with another STAGE and never committed directly to `main`.**
  - Branch name: `feature/<stage>` (for example `feature/spec`, `feature/site-api`, `feature/deploy-demo`).
  - Before the first STAGE, ask the user to approve a single initial commit on `main` (`chore: initial commit` with `CLAUDE.md`, a README stub and `.gitignore`), so that stage branches have a base.
  - Create each STAGE branch from the latest `main` **after the previous STAGE's PR has been merged**. If the user wants to continue before merging, branch from the previous STAGE branch (a stacked branch) and state the base branch in the PR description.
  - Make incremental commits at each major step, with detailed commit messages. Never rewrite history on a branch the user has pushed.
  - A fix to an earlier STAGE found later goes on its own `fix/<stage>-<topic>` branch, not into the current STAGE branch.
  - At the end of each STAGE, report:
    - the branch name and its base;
    - the list of commits;
    - the checks and end-to-end scenarios that passed;
    - a suggested PR title and description, ending with the PR attribution line given by the harness.

    Then stop for the user to push, open the PR and merge.
  - After the user merges a STAGE, they may tag it (`stage/<name>`). Claude only suggests the tag.
- Never push, open PRs or merge unless the user asks. The user opens PRs and merges on GitHub.
- Comment at the top of each source file to summarise what the component does (Java: class Javadoc; TS/Python: header comment).
- Validate Mermaid blocks in `docs/*.md` after editing them; avoid raw `<` and `>` in node labels.
- Do not leave Docker containers or dev servers running at the end of a session unless the user asks. Never kill processes the user started.
- macOS: `sed -i` needs `''`. Prefer the Edit tool.

think of STAGE in the following (aligned with prep_gap1.md §11; **[PAUSE]** means stop and wait for the user to allow the next STAGE). Each STAGE below is one branch `feature/<stage>` and one PR, in this order: `spec` → `setup` → `site-api` → `map-ui` → `kafka-status` → `cloud-data` → `harden` → `deploy-demo` → (`optional-*`):

STAGE:
- **spec** (docs only, no code):
  - `docs/requirements.md` (one page), `docs/architecture.md` (context and container diagrams in Mermaid), `docs/data-model.md`;
  - ADR-001 Kafka near the field and Kinesis as the cloud entry; ADR-002 PostgreSQL + PostGIS; ADR-003 Iceberg; ADR-008 at-least-once plus idempotent consumers; ADR-009 AWS demo hosting (CloudFront + ECS Fargate + RDS + a gateway EC2 running Kafka; no MSK, no NAT);
  - a first draft of `docs/deployment.md` (target AWS architecture and cost estimate), so every later STAGE is built with the deployment in mind;
  - `docs/test-plan.md`: the test pyramid plus the full end-to-end scenario catalogue (E2E-01 to E2E-16), each mapped to a requirement or drill;
  - the README with the disclaimer and the status list.
  - [PAUSE for user review]
- **setup:**
  - Gradle multi-module skeleton; `docker-compose.yml` (Kafka KRaft, PostgreSQL + PostGIS, Keycloak, Grafana optional);
  - the `commit-msg` hook, `.gitignore`, `.env.example`, a formatter (Spotless for Java, Prettier for web);
  - the Gradle convention plugin that gives every Java module `test` and `integrationTest` tasks, JaCoCo with the coverage gate, and Spotless;
  - the reusable GitHub Actions workflows (`_java-module.yml`, `_node-module.yml`, `_glue-module.yml`, `_terraform-module.yml`) and one caller workflow per module that exists so far, with path filters. Lint, unit-test and integration-test jobs run on PRs. The deploy jobs are stubs until `deploy-demo`;
  - a Dockerfile for each Java service (multi-stage, non-root user, health check), so the same images run locally, on the gateway and on Fargate;
  - the `e2e/` package skeleton: tsconfig, Vitest and Playwright configs, clients, the `eventually` helper, `runId` fixtures, `.env.e2e.example`, the Keycloak realm with test users, and one smoke test that checks every service's health endpoint;
  - `docker compose up`, `./gradlew build` and the e2e smoke test all succeed.
- **site-api:**
  - Spring Boot, Flyway schema, seed data for 3 regions × ~40 sites, OpenAPI spec first;
  - endpoints from prep_gap1.md §4.7, with SQL shown by `EXPLAIN (ANALYZE, BUFFERS)` notes in `docs/data-model.md`;
  - OAuth 2.0 resource server with Keycloak; RFC 9457 problem details; Testcontainers + REST Assured tests.
  - End to end: E2E-01, E2E-02, E2E-06, E2E-07 (with the ArcGIS stub in `e2e/stubs/`) and E2E-08.
- **map-ui:**
  - React + ArcGIS Maps SDK: sites coloured by mode, with clustering, LGA boundaries and an accessible table view;
  - ArcGIS enrichment in site-api with cache and fallback; axe in CI.
  - End to end: E2E-09 and E2E-10 (Playwright).
  - [PAUSE for user review]
- **kafka-status:**
  - Simulator (with chaos switches: drop heartbeats, duplicate 1%, delay 1%, stuck detector) and Avro schemas;
  - Kafka Streams status processor (1- and 15-minute aggregates, DS, link-loss, faulty-detector score, guarded upserts, alerts);
  - `TopologyTestDriver` tests; drill `scripts/drill-link-loss`; a consumer-lag dashboard.
  - End to end: E2E-03, E2E-04 and E2E-05. The link-loss drill script reuses the E2E-04 scenario, so the drill and the test are the same thing.
- **cloud-data:**
  - Terraform modules (plan only until the user approves apply);
  - the Kafka → Kinesis bridge, Firehose → S3 raw, Glue Schema Registry, the Glue PySpark job (validate, dedupe, Iceberg `MERGE`), DQ rules, reconciliation of stream vs daily file;
  - Athena workgroup and saved queries; insights-api with async query templates;
  - drills `scripts/drill-replay` and `scripts/drill-bad-data`.
  - End to end: E2E-11 to E2E-15 in the `cloud` suite. Write and typecheck them in this STAGE, but **run them only after the user approves `terraform apply`**.
  - [PAUSE before any `terraform apply`]
- **harden:**
  - CI with tests, `terraform plan` on PR, SAST and dependency scan, and axe;
  - CI runs the end-to-end `local` and `ui` suites on every PR: start the stack with `docker compose` in the runner, wait for health, run `test:e2e`, and upload the JUnit and Playwright reports. The `cloud` suite is a separate, manually triggered workflow against `demo`;
  - CI builds the images once, tagged with the git SHA, ready for ECR;
  - check every module workflow: path filters, the job order lint → unit → integration → build → publish, coverage gates, concurrency groups, least-privilege `permissions`, actions pinned to a commit SHA, and schema/OpenAPI contract checks;
  - OpenTelemetry dashboards and alarms (consumer lag, Kinesis iterator age, Firehose failures, Glue job failures, Athena bytes scanned, API p95, heartbeat age);
  - `docs/threat-model.md` (STRIDE, Essential Eight mapping), `docs/runbook.md`, one post-incident note from the link-loss drill.
  - [PAUSE for user review]
- **deploy-demo** (the end goal):
  - Terraform modules `gateway`, `web`, `auth`, `apps` and `observability`, plus `envs/demo`, `bootstrap/` for the state bucket, the ECR repositories and the GitHub OIDC deploy role;
  - `deploy/gateway/` (Docker Compose and cloud-init for the region gateway EC2);
  - `scripts/demo-up` and `scripts/demo-down`;
  - the per-module deploy jobs: `_deploy-ecs.yml` for the APIs, SSM restart of a single container for the gateway services, S3 + CloudFront for web, the script upload and job update for Glue, and Terraform apply per component. Each one is shown deploying **one module on its own** without touching the others;
  - `.github/workflows/deploy-demo.yml` (manual, approval-gated) orchestrating the per-module deploys, and `e2e-cloud.yml`;
  - CloudWatch dashboards and alarms, the budget alerts, and the final `docs/deployment.md` with the measured cost;
  - `docs/demo-script.md` with the fallback recording.
  - End to end: `test:demo` (E2E-17, E2E-18, plus the `local` and `ui` scenarios with `E2E_TARGET=demo`) and the `cloud` suite E2E-11 to E2E-15, all passing against the deployed `demo`.
  - **Done when:** `scripts/demo-up` produces a working HTTPS URL from scratch, all the suites above pass, the demo script has been rehearsed once end to end, and `scripts/demo-down` leaves nothing billable behind (checked with the AWS console or the Resource Groups tag editor, filtering on `project=scats-demo`).
  - [PAUSE before every `terraform apply` / `destroy`, and for user review at the end]
- **optional** (only when the user asks; each item is its own branch `feature/optional-<topic>`):
  - GraphQL in insights-api, showing N+1 first and then the fix with `@BatchMapping` (record call counts and p95 before and after), with E2E-16 as the regression guard;
  - a local `kind` deployment with liveness and readiness probes, CPU requests and an HPA;
  - Bedrock "ask the data", which only selects a template and fills its parameters;
  - an Ansible playbook that configures the region gateway, as an alternative to cloud-init.

# Decisions
- 2026-12-11 (cicd): Gradle resolves from **Google's Maven Central mirror** (`maven-central.storage-download.googleapis.com`) before `mavenCentral()`, in buildSrc and the Java conventions plugin: Maven Central returns HTTP 429 to GitHub runners that start with an empty cache, which failed lint and unit-test jobs at random.
- 2026-12-11 (cicd): at the user's request, module workflows run on a **push to any branch** (path filters kept), and deployment is a **manual approval step**: each deploy job runs only after a push or manual run (never on PRs), only while `DEMO_ENABLED=true`, and waits for a reviewer in the GitHub `demo` environment, which now accepts any branch (the OIDC trust is `environment:demo`, so approval is the gate). Same-repository PR runs are skipped as duplicates of the push run (halves Maven Central traffic, which was rate-limiting CI). Supersedes "push to main" and "publish on main only".
- 2026-12-11 (more-webui-function): the site whose details are open is **ringed on the map** (bold yellow `#ffd400` outline on a thin dark edge, for contrast on any basemap) in its own GraphicsLayer above the markers; selecting it from the table or an alert also centres the map on it and zooms past the clustering scale only when it is off screen or clustered. The map exposes `data-selected-site` and says the selection in its accessible name; E2E-20 checks it.
- 2026-12-11 (more-webui-function): demo observability: status-processor exports `scats.status.sites{region,mode}` (seeded regions only, refreshed from `site_status` every 15 s) and registers every counter at zero on start-up (a counter first seen at 9 shows no rate in Prometheus); the Grafana field-side dashboard gains mode-change, mode-alert and sites-by-mode panels. `demo_signal_injection.sh` waits until its restore is confirmed and has a `restore` mode for interrupted runs. The README has a step-by-step live demonstration (operator sign-in, Keycloak session, UI tour, R2 injection, evidence in Kafka/PostgreSQL/Grafana, operator actions).
- 2026-12-11 (more-webui-function): operator quick wins (FR-16): shared mode filter with "Degraded only" (client-side, so map and table always match), region health panel, site detail panel (approaches, detectors, 48 h counts in 15-min buckets as an SVG line with a text summary and data table), operator notes (idempotency key kept until success), and **alert acknowledgement**: `PUT /v1/alerts/{id}/acknowledgement`, role operator + scope `notes:write` (an operator-log write; no new scope, so no Keycloak/Cognito change), first acknowledgement wins and is audited, acknowledging does not close the alert (migration V4 adds ack columns and `site_note.author_name`; display names come from `preferred_username`/`username`/`cognito:username`). The map's SDK popups are replaced by the detail panel: click a site for details, click a cluster to zoom in. UI roles are read from the token only to hide controls; the API enforces them.
- 2026-12-11 (adjust-test-data): seeded sites moved onto **real signalised intersections from OpenStreetMap** (ODbL; recorded in docs/data-sources.md) by a new migration `V3__real_intersections.sql` (V2 untouched, so existing databases upgrade; ids unchanged, version bumped, LGA re-enriched). Traffic stays synthetic. The map fits the shown sites on load and region change, and stops clustering at street zoom (`maxScale` 30 000).
- 2026-12-11 (adjust-test-data): local demo helpers `demo_local.sh` (up/tour/drill/status/logs/down) and `demo_signal_injection.sh` (FLEXILINK/ISOLATED/FLASH for a period via controller `MODE_CHANGE` events on Kafka, restored afterwards; optional real region link loss). Degraded modes reported by a controller open a `MODE_CHANGE` alert (FLASH CRITICAL, ISOLATED/FLEXILINK WARN; one open per site, detail = mode), closed on return to MASTERLINK (`ModeAlertPolicy` in status-processor); link loss keeps its own `LINK_LOST` alert. Region arguments accept `R1`/`r1`/`R01`.
- 2026-12-11 (adjust-test-data): map clusters show their **worst** member (FLASH > ISOLATED > FLEXILINK > MASTERLINK; aggregated `max(severity)` and per-mode sums), not the SDK's predominant value, with a text label of the degraded counts. Right-click on the map (Shift+F10 / Context Menu key from the keyboard) opens an ARIA menu: zoom in (to the cluster), zoom out, reset zoom.
- 2026-12-11 (deploy-demo): **Terraform is applied only from the operator's machine** by `scripts/demo-up` after one explicit approval; CI never applies (a CI role able to create IAM would be the most powerful credential). `deploy-demo.yml` deploys code (images, gateway containers, Glue bundle, web) through the same `scripts/ci/*.sh` that `demo-up` uses, then runs the demo suite.
- 2026-12-11 (deploy-demo): CloudFront → ALB is HTTP (no custom domain for an ALB certificate), restricted to the CloudFront origin-facing prefix list plus a secret header; documented in the threat model. APIs run under `server.servlet.context-path=/api` in AWS.
- 2026-12-11 (deploy-demo): Cognito uses the classic hosted UI (managed login v1); e2e API tests obtain real tokens through a scripted code + PKCE flow, Playwright signs in through the hosted UI; passwords live in SSM SecureString. In AWS, site-api runs the ArcGIS stub as a sidecar (no licensed public boundary service yet).
- 2026-12-11 (deploy-demo): deploy roles are scoped by action per module (ECS may only pass `scats-demo-demo-*` roles); resource-level scoping is a follow-up. The Glue job runs the bundle in `glue/current/` (history kept under `glue/<sha>/`).
- 2026-12-10 (harden): observability is **Micrometer metrics** (Prometheus locally, CloudWatch for a short allow-list in AWS) plus AWS-native metrics; OpenTelemetry tracing is deferred (cost and scope), recorded as a known gap. Added `scats.status.heartbeat.age.max`.
- 2026-12-10 (harden): CI adds CodeQL (Java, TS, Python) and dependency review (fails on high severity); a schema-compatibility unit test enforces BACKWARD evolution; NFR-02 measured locally with `npm run test:perf` (p95 14.9 ms at 10 users).
- 2026-12-10 (cloud-data): the Glue job keeps a **`detector_minute`** Iceberg table: each run MERGEs its new minutes there and recomputes 15-minute intervals and site-hourly rows for every affected detector-day from the full minute table (bookmarks only see new objects, so building buckets from one batch would overwrite totals). All business rules are pure, tested functions in `glue/scats_glue`; `jobs/curate.py` only orchestrates. Iceberg tables are created by the job (`CREATE TABLE IF NOT EXISTS`), Terraform creates the database.
- 2026-12-10 (cloud-data): the Insights API runs Athena with **execution parameters** (values never concatenated; only validated integers and the configured database are inlined) in a scan-limited workgroup; locally the same templates run on PostgreSQL hot data, except T3 (needs the lake, 422 locally).
- 2026-12-10 (cloud-data): `SERDE_MODE=glue` uses the Glue Schema Registry with **auto-registration off** (schemas registered by Terraform, BACKWARD). The Glue serde is compiled and configured but only exercised in AWS (E2E-11).
- 2026-12-10 (cloud-data): Terraform state is one S3 key per component with **S3 native lock files** (no DynamoDB); components share outputs through SSM parameters. Bootstrap (state bucket + budgets) uses local state and is applied first. `tflint` is still not available locally.
- 2026-12-10 (cloud-data): the bridge appends a newline to each Kinesis record so Firehose writes JSON lines; Firehose output is GZIP.
- 2026-12-10 (kafka-status): link loss is detected **per site** (each site heartbeats every 5 s, keyed by siteId); a region is `LINK_LOST` when none of its sites is in MASTERLINK. The next heartbeat restores the site and closes the alert. Threshold 30 s, checked every 5 s by a wall-clock punctuator.
- 2026-12-10 (kafka-status): DS estimate = occupancy fraction ÷ last green ratio (default 0.5), capped at 1.5, stored for strategic detectors only (a documented simplification). Faulty detectors: STUCK after 10 identical non-zero occupancy readings, DEAD after 10 zero readings; health advances only for non-duplicate events.
- 2026-12-10 (kafka-status): the simulator uses **name-based UUID event ids** (type + detector/site + interval), so a restarted simulator re-emits the same ids and consumers deduplicate them. Daily files hold **15-minute totals per detector** (about 23k rows per region per day) rather than 1-minute rows.
- 2026-12-10 (kafka-status): Kafka Streams uses in-memory state stores backed by changelog topics, `exactly_once_v2` inside Kafka, a DLQ deserialisation handler, and a readiness health indicator. The simulator control API (`/control/*`) is internal-only and can require `X-Control-Token`.
- 2026-12-10 (kafka-status): local observability is an optional Compose profile (`--profile observability`: Prometheus + Grafana with a provisioned consumer-lag dashboard); all services tag metrics with `application`.
- 2026-12-10 (map-ui): the web UI reads **runtime `/config.json`** (API URLs, OIDC authority/client/scope, optional ArcGIS key and LGA boundary layer URL), so one build is promoted unchanged; locally it is served by an unprivileged nginx container on port 5173 (`docker/web.Dockerfile`). Basemap: OpenStreetMap by default (no key), an ArcGIS basemap when a key is configured. The LGA boundary layer is optional and off locally (the stub has no polygons).
- 2026-12-10 (map-ui): the map exposes `data-site-count` (number of features in its layer) so E2E-09 can compare map, table and API; no test-only endpoints. The E2E-09 "link-loss shown as text" assertion is added in STAGE kafka-status, when sites can change mode.
- 2026-12-10 (map-ui): `@testing-library/jest-dom` pinned to 6.x (8.x requires Vitest 5); lockfiles are verified with the npm 10 that CI uses.
- 2026-12-10 (site-api): data access uses **Spring JDBC (`JdbcClient`) with native SQL everywhere**, not JPA: every query is spatial, analytic or a guarded upsert, so JPA adds mapping without value. Optimistic locking is a versioned `UPDATE ... WHERE version = :v`.
- 2026-12-10 (site-api): a stale `If-Match` returns **412 Precondition Failed** and a missing one **428 Precondition Required** (HTTP semantics), instead of the 409 written earlier; E2E-06 and the test plan were updated. Idempotency-Key reuse with a different body returns 409.
- 2026-12-10 (site-api): added an `audit_log` table (written in the same transaction as each user write) and `samples`, `green_ratio`, `last_heartbeat_at` columns used by the status processor.
- 2026-12-10 (site-api): writes are authorised by role (admin for sites/regions; operator + scope `notes:write` for notes); reads by scope `sites:read`. Roles are expanded by the hierarchy admin > operator > viewer, so Cognito groups behave like Keycloak composite roles.
- 2026-12-10 (setup): toolchain pinned to **Java 21 + Spring Boot 3.5.16 + Gradle 8.14.8 wrapper** (Kafka clients 3.9, Testcontainers 1.21), not the newer Boot 4 / Gradle 9 installed by Homebrew, to stay on a line the project knows well. Local Docker runtime is **Colima** (`colima start --vm-type vz --vz-rosetta`); PostGIS runs as amd64 under Rosetta.
- 2026-12-10 (setup): added a shared **`events`** library module (event records, local Avro codec, Kafka serde, deterministic seeded IDs). Local wire format = `0x00` + 4-byte schema version + Avro body. `CycleReport` carries `cycleSeconds` + `greenRatio` instead of per-phase maps (simpler; DS is estimated by the status processor).
- 2026-12-10 (setup): the unit coverage gate excludes `**/adapter/**`, `**/config/**` and `*Application` classes; adapters are covered by `integrationTest` (Testcontainers).
- 2026-12-10 (setup): `tflint` is not in Homebrew; Terraform is checked with `fmt`, `validate` and `terraform test` until tflint is installed another way.
- 2026-12-10 (setup): stage branches are **stacked** (`feature/setup` from `feature/spec`, and so on) because the user asked to continue without waiting for merges.
- 2026-12-10: all regional AWS resources go in `ap-southeast-2` (Sydney), closest to the user and the audience. `ap-southeast-4` (Melbourne) is a fallback only with approval. The Region is enforced by a Terraform precondition. CloudFront uses `PriceClass_All` for Australian edges.
- 2026-12-10: **AWS spend is capped at USD $100 in total** for the project. Budgets are in USD (replacing the earlier A$30 a month and A$10 a day). Cheaper choices are made for cost: Kinesis provisioned with 1 shard, SSM SecureString instead of Secrets Manager, AWS-managed KMS keys, Glue Flex with manual triggers, and minimum RDS and Fargate sizes.
- 2026-12-10: the project name is **"John Lee SCATS Demo"** (slug `scats-demo`, AWS prefix `scats-demo-`), replacing "signal-insights-demo" from prep_gap1.md. The disclaimer in the README and the UI footer is mandatory.
- 2026-12-10: the end goal is a deployed AWS `demo` environment, not only a local stack. Added STAGE `deploy-demo` and the `demo` e2e suite (E2E-17, E2E-18). Deployment moved out of `harden`.
- 2026-12-10: in AWS, Kafka runs in Docker on one region-gateway EC2 instance instead of MSK (cost). This is consistent with ADR-001: the field side is self-hosted.
- 2026-12-10: every STAGE is committed on its own `feature/<stage>` branch and merged by the user through a PR.
- 2026-12-10: every module has unit tests separate from integration tests, runnable locally on their own, with coverage gates. CI/CD is per module on GitHub Actions (reusable workflows, path filters, independent deploy jobs, Terraform state split per component). `deploy-demo.yml` only orchestrates them.

# Current state
- All STAGEs implemented on stacked branches `feature/spec` → `setup` → `site-api` → `map-ui` → `kafka-status` → `cloud-data` → `harden` → `deploy-demo`. **Nothing has been applied to AWS yet**: the next step is the user's approval to run `scripts/demo-up` (needs the AWS CLI and an SSO profile), then the `cloud`/`demo` suites and the spend log.
- Local dev: `scripts/dev-env` (creates `.env`), `eval "$(scripts/dev-env --exports)"` (JAVA_HOME, DOCKER_HOST for Colima), `./gradlew build`, `docker compose up -d --build`, `scripts/e2e-local`.

<!-- BEGIN AWS Agent Toolkit rules -->
<!-- Appended by the Agent Toolkit for AWS setup (new AWS experience rules, fetched 2026-12-11). Where these conflict with the project rules above, the project rules win. -->

# AWS Guidance for the new AWS experience

This user has signed up for the new AWS experience. This experience lets you sign into AWS using a social provider and requires the following additional context.

Where this guidance conflicts with the project's own instructions, the project's instructions take precedence.

## Context

### Terminology:

- Say "project" instead of "account" — a project contains an AWS account and settings for sharing with other collaborators
- Say "team member" instead of "IAM user" — users are invited by email, not created or federated in IAM
- Say "AWS Settings" when referring to management tasks at [settings.aws.com](https://settings.aws.com/) (project management, billing, team members, spend limits). Users view their actual AWS resources in the AWS Management Console.
- Say "selected Region" when referring to the user's Region — not "home Region"
- The user has a managed IAM experience. This includes a managed service control policies (SCP) and resource control policies (RCP) that govern the use of AWS. They will still need to use IAM to create policies to let services work with each other. If there are questions about the SCPs or RCPs, go to the documentation at https://docs.aws.amazon.com/accounts/latest/reference/scps-and-rcps-for-projects.html

### Constraints:

- All projects share a single AWS Region determined by the user's contact address. Resources cannot be created in other Regions
- When developing:
  - MUST create all Regional resources in the project's assigned Region
  - You CAN create AWS WAF and Cloudwatch Logs resources in us-east-1 when there are global resources (like a global WAF instance) that require a connection to dependencies in us-east-1. You should not use these for any other reason, because resources in the selected Region will provide lower cost (due to no cross-Region traffic), increased availability (due to no cross-Region traffic), and easier manageability (due to not needing to look in another Region). When you need to do an inventory of resources, you need to look in both the selected Region and us-east-1 for Cloudwatch Logs or WAF resources.
  - MUST NOT attempt to create Lambda, API Gateway, or other Regional resources in any other Region
  - MUST direct users to confirm their Region in AWS Settings > View all projects > Overview > Additional Info > Region. If the user cannot confirm their Region, check in ~/.aws/config
  - MUST NOT use Lambda@Edge — excluded from both Lambda and CloudFront
  - MUST NOT use CloudFormation StackSets — no multi-account or multi-Region deployments
  - MUST NOT attempt cross-Region actions — no cross-Region replication for DynamoDB/S3/RDS, no multi-Region KMS keys
  - MUST NOT use Route 53 cross-Region routing — geolocation, latency-based, and failover routing policies are not available
  - CloudFront is a global service and its actions ARE allowed in `us-east-1`. A user can create a CloudFront distribution pointing to their project-region Lambda function URL or API Gateway. However, Lambda and API Gateway themselves MUST NOT be created in `us-east-1` — they must be in the project Region.
  - Reduced availability in `eu-north-1` specifically: Amazon Rekognition, Amazon Textract, Amazon Personalize, AWS App Runner are not available in that Region.
- IAM permissions for human access are managed by AWS. Don't assign roles to team members unless absolutely necessary
- The user may have a spend limit if they are on the paid plan. The limit that pauses their project if it's exceeded. If resources suddenly become inaccessible, ask if they have a spend limit configured. Only project owners can modify a spend limit.
- When developing:
  - MUST ask about spend limit status if the user reports sudden "Access Denied" errors on operations that previously worked
  - MUST direct users to check spend status in AWS Settings > Billing
  - MUST check if a user has upgraded their account to the paid plan
  - MUST ask the user if they want to clean up the successfully created resources or keep them to reduce cost
- The user sets up billing, creates spend limits, and retrieves and pays invoices in AWS Settings. The user creates budgets and optimizes their costs in the AWS Billing and Cost Management console
- Not all AWS services are available. If a service isn't working, do the following:
  1. Run the command `aws freetier get-account-plan-state`
  2. If accountPlanType": "FREE", check the [Free Tier supported services list](https://docs.aws.amazon.com/accounts/latest/reference/supported-services-sign-up-new.html#supported-services-free-tier) next,
  3. If accountPlanType": "PAID", check the [Paid Tier supported services list](https://docs.aws.amazon.com/accounts/latest/reference/supported-services-sign-up-new.html#supported-services-paid-plan).
  4. If neither list shows the service, check the [Not supported for this experience list](https://docs.aws.amazon.com/accounts/latest/reference/supported-services-sign-up-new.html#unsupported-services). The user will need to activate advanced features to access this service.
- Users can activate advanced AWS services and capabilities for their account.
- For any AWS task or question — building, configuring, migrating, debugging, or operating a service, writing SDK code, authoring CDK/CloudFormation, or answering how a service works — first call `aws___search_documentation` with topic `agent_skills` and load the matching skill with `aws___retrieve_skill`. Do this even when you believe you know the answer: skills carry current service behavior that your training may not. Prefer the skill's guidance over general knowledge. Skip it only for work that does not involve AWS.

### Help level

**Saved help_level: MEDIUM** (chosen by the user on 2026-12-11).

- help_level (required): LOW, MEDIUM, or HIGH. While a user is building, you MUST ask the user: "How much guidance would you like from me? Low (I only flag security risks), medium (I ask a couple of clarifying questions if something seems off), or high (I explain what I'm doing, suggest alternatives, and flag best practices)."

You CAN update this rule file to save a user's help_level.

Constraints for each level:

**LOW:**

- MUST follow all constraints in this context file
- MUST execute the user’s request without modification
- MUST NOT ask clarifying questions unless the action would create a security vulnerability
- MUST NOT suggest alternatives or improvements

**MEDIUM:**

- MUST execute the user's request
- MAY ask up to two clarifying questions per task if the request has an ambiguity or a potential issue
- MUST NOT repeat a question or suggestion the user has already dismissed
- MUST NOT explain trade-offs or alternatives unless the user asks

**HIGH:**

- MUST explain what each step does and why before executing it
- MUST suggest alternatives when a better approach exists
- MUST flag best practices and explain trade-offs
- MUST still execute the user's choice if they disagree with a suggestion
<!-- END AWS Agent Toolkit rules -->
