# John Lee SCATS Demo

> **Disclaimer:** John Lee SCATS Demo is a personal learning project using synthetic data. It is not affiliated with, endorsed by or connected to Transport for NSW. SCATS is a product of Transport for NSW.

A small signal-data platform modelled on the public SCATS Evolution material. A simulator produces detector counts and controller events, which flow through Kafka, Kinesis, Glue and Athena. Java Spring Boot APIs and an ArcGIS map serve the results. The project's end goal is a short-lived demonstration environment in AWS (`ap-southeast-2`).

Project rules for contributors and coding agents are in [CLAUDE.md](CLAUDE.md).

## Documents

| Document | Contents |
| --- | --- |
| [Requirements](docs/requirements.md) | Users, FR-01..FR-16, NFR-01..NFR-12, out of scope |
| [Architecture](docs/architecture.md) | Context and container diagrams, key flows, cross-cutting concerns |
| [Data model](docs/data-model.md) | PostgreSQL + PostGIS schema, Avro events, Kafka topics, lake zones, Iceberg tables, DQ rules, query templates |
| [Test plan](docs/test-plan.md) | Test pyramid, per-module unit tests, E2E-01..E2E-20, traceability |
| [Deployment](docs/deployment.md) · [AWS readiness](docs/aws-readiness.md) · [Demo script](docs/demo-script.md) | AWS demo architecture, cost, demo-up/down, CI/CD; the checklist and verified cost estimate for the first AWS deployment; 10-minute walkthrough |
| [Threat model](docs/threat-model.md) · [Runbook](docs/runbook.md) · [Data sources](docs/data-sources.md) | Security review, operations, licences |
| [ADRs](docs/adr/) | 001 Kafka + Kinesis · 002 PostgreSQL + PostGIS · 003 Iceberg · 008 Idempotent consumers · 009 AWS demo hosting |

## Run locally

Prerequisites: JDK 21, Docker (Colima or Docker Desktop), Node.js 20+.

Quickest path: `./demo_local.sh` (build + start + URLs), `./demo_local.sh tour` (guided walkthrough with the link-loss drill), `./demo_local.sh down`. For a presenter-led walkthrough, follow [Live demonstration](#live-demonstration-local-about-15-minutes) below.

While it runs, `./demo_signal_injection.sh [seconds] [region|all]` makes FLEXILINK, ISOLATED and FLASH appear for a set period (controller mode-change events through Kafka); each degraded site opens a `MODE_CHANGE` alert in the web alerts panel (FLASH critical, ISOLATED/FLEXILINK warning), and everything is restored to MASTERLINK at the end; `LINK_LOSS=R1` also drops a region's link (`LINK_LOST` alerts). `./demo_signal_injection.sh restore` puts every seeded site back to MASTERLINK if a run was interrupted. Sites sit on real signalised intersections (OpenStreetMap, ODbL); all traffic is synthetic.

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
| Grafana (`OBSERVABILITY=1 ./demo_local.sh`; anonymous viewer) | http://localhost:3000 |
| Prometheus (same profile) | http://localhost:9090 |

## Live demonstration (local, about 15 minutes)

A step-by-step script for showing the system to someone: start it, sign in as an operator, see that session in Keycloak, tour the UI, inject degraded signal modes into region R2 for 200 seconds, follow the injected events through Kafka, PostgreSQL and Grafana, and act on them as the operator. Everything runs on your machine; nothing touches AWS. Times, site IDs and street names in the sample output will differ on your run (the injection picks sites at random).

You need two terminals and a browser. All commands run from the repository root.

### 1. Start the stack with Grafana

```bash
OBSERVABILITY=1 ./demo_local.sh
```

This starts Colima if Docker is not running, creates `.env` with random local passwords (first run only), builds the service jars and images, starts every container (PostGIS, Kafka, Keycloak, the ArcGIS stub, site-api, insights-api, status-processor, simulator, web, plus Prometheus and Grafana), and waits until all are healthy. The first run takes a few minutes; `SKIP_BUILD=1 OBSERVABILITY=1 ./demo_local.sh` restarts without rebuilding. It ends by printing the URLs:

```text
John Lee SCATS Demo is running locally (synthetic data)
  Web UI            http://localhost:5173
  site-api          http://localhost:8081   (OpenAPI: http://localhost:8081/openapi.yaml)
  ...
  Grafana           http://localhost:3000   Prometheus http://localhost:9090
```

Get the two passwords you need (they exist only in your git-ignored `.env`):

```bash
grep -E '^(E2E_OPERATOR_PASSWORD|KEYCLOAK_ADMIN_PASSWORD)=' .env
```

### 2. Sign in to the web UI as the operator

1. Open http://localhost:5173 and select **Sign in**.
2. The browser goes to the Keycloak sign-in page of the realm **John Lee SCATS Demo (local)**. Enter user `operator` and the `E2E_OPERATOR_PASSWORD` value.
3. You return to the app; the header shows **Signed in as operator**.

What happened: an OpenID Connect authorisation-code flow with PKCE. The access token carries the realm role `operator` (which includes `viewer`) and the scopes `sites:read notes:write`. The UI only uses the role to show or hide controls; the Site API checks the role and scope on every request.

### 3. Show the operator's session in the Keycloak admin console

Use a second browser window (a private window keeps the admin login separate from the app's).

1. Open http://localhost:8180/admin and sign in as `admin` with the `KEYCLOAK_ADMIN_PASSWORD` value. The yellow "temporary admin user" banner is expected for a local development server.
2. Make sure the current realm (top of the left menu) is **John Lee SCATS Demo (local)**. If it shows `master`, choose **Manage realms** and select `scats-demo`.
3. Select **Sessions** in the left menu. You see one row for the operator:

   | User | Type | Started | Last access | IP address | Clients |
   | --- | --- | --- | --- | --- | --- |
   | operator | REGULAR | 12/11/2026, 2:33:45 PM | 12/11/2026, 2:33:45 PM | 172.18.0.1 | scats-demo-web |

   The IP address is the Docker network gateway (the browser reaches Keycloak through Docker's port mapping); `scats-demo-web` is the public PKCE client of the web UI.
4. Select **Users**, then **operator**:
   - **Role mapping** shows the `operator` realm role;
   - **Sessions** shows the same session, with **Logout all sessions**. Logging out ends the single sign-on session, so the next sign-in must authenticate again; an access token already issued stays valid until it expires (15 minutes in this realm).

### 4. Tour the UI

| Area | What it shows | Try this |
| --- | --- | --- |
| Header and footer | Product name, who is signed in, **Sign out**; the disclaimer on every page | |
| **Region** filter | All regions, or one of R01 Parramatta CBD, R02 Sydney CBD, R03 Liverpool CBD, with the link state of each | Pick R02: the map zooms to the Sydney CBD |
| **Mode** filter | All modes, **Degraded only (not MASTERLINK)**, or one mode; "N of M sites shown". It filters the map and the table together | |
| **Map** tab | ArcGIS map on an OpenStreetMap basemap. 120 sites on real signalised intersections; each mode has its own shape, colour and text label (● MASTERLINK, ▲ FLEXILINK, ■ ISOLATED, ◆ FLASH; the legend under the map explains them) | Zoom in until clusters split into intersections |
| Clusters | At city zoom, nearby sites are grouped. A cluster takes the shape and colour of its **worst** site (FLASH > ISOLATED > FLEXILINK > MASTERLINK), shows its site count, and lists its degraded sites as text above it | Click a cluster to zoom into it |
| Right-click menu | On a cluster: titled with its summary, **Zoom in to this cluster**, **Zoom out**, **Reset zoom**. On a site: **Show site details** as well. From the keyboard: focus the map and press Shift+F10 | |
| **Table** tab | The same sites as an accessible table (site, name, region, LGA, mode as text, open alerts, faulty detectors). Arrow keys switch between Map and Table | Select a site ID |
| **Region health** panel | For each region: link state, heartbeat age, sites per mode, open alerts | Select R02 to filter to it; select it again to clear |
| **Site details** panel | Opened from a map click, a table site ID, an alert or the right-click menu: mode and since when, LGA, last heartbeat, faulty detectors, approaches and detectors, a 48-hour counts chart for a chosen detector (with a text summary and a data table), and operator notes | Choose another detector |
| **Operator notes** (operator) | Add a note to a site; notes list the author's name and time. A retry after a failure never adds the note twice (idempotency key) | Add "Pre-demo check" |
| **Open alerts** panel | Open alerts with type, site, detail and time, and the unacknowledged count. New alerts are announced to screen readers. Operators get **Acknowledge** with an optional comment | |

A `viewer` sees the same data but no note form and no **Acknowledge** buttons; the API refuses those writes with 403.

### 5. Inject degraded signal modes into R2 for 200 seconds

In the second terminal:

```bash
./demo_signal_injection.sh 200 R2
```

`R2` is accepted for region `R02` (Sydney CBD). The script picks 3 random MASTERLINK sites for each of FLEXILINK, ISOLATED and FLASH, publishes a controller `MODE_CHANGE` event for each to Kafka, prints the region's counts every 10 seconds, and after 200 seconds sets exactly those sites back to MASTERLINK and waits until the restore is confirmed. Ctrl-C or closing the terminal restores early.

```text
Injecting signal conditions for 200s (region: R02)
  FLEXILINK R02-S035 R02-S024 R02-S030
  published 3 MODE_CHANGE -> FLEXILINK
  ISOLATED  R02-S029 R02-S021 R02-S006
  published 3 MODE_CHANGE -> ISOLATED
  FLASH     R02-S037 R02-S019 R02-S010
  published 3 MODE_CHANGE -> FLASH
  Watch http://localhost:5173 (Map or Table; alerts panel on the right). Ctrl-C restores early.
  14:34:11  MASTERLINK=31 FLEXILINK=3 ISOLATED=3 FLASH=3  open alerts=9  (199s left)
  ...
Restoring injected sites to MASTERLINK
  published 9 MODE_CHANGE -> MASTERLINK
  all 9 injected sites are back in MASTERLINK; their MODE_CHANGE alerts are closed
  14:37:40  MASTERLINK=40 FLEXILINK=0 ISOLATED=0 FLASH=0  open alerts=0
```

Keep the copied site IDs handy for the next steps.

### 6. Show that the R2 cluster changed (the operator's view)

The UI refreshes every 10 seconds, so changes appear within about 10 seconds of the injection.

1. Set **Region** to *All regions* and **Mode** to *All modes*, on the **Map** tab. Before the injection the three clusters (Parramatta, Sydney CBD, Liverpool) are green circles labelled 40.
2. The **Sydney CBD cluster turns into a red diamond** (its worst site is FLASH) with the label **FLASH 3 · ISOLATED 3 · FLEXILINK 3** above it. The Parramatta and Liverpool clusters stay green.
3. Right-click the Sydney cluster: the menu is titled **40 sites: FLASH 3 · ISOLATED 3 · FLEXILINK 3**. Choose **Zoom in to this cluster**, then zoom in once more: the nine intersections show as ◆ FLASH, ■ ISOLATED and ▲ FLEXILINK markers with their mode written next to them; the other 31 stay ● MASTERLINK.
4. **Region health**, row R02: link still **Up** with a heartbeat a few seconds ago (the controllers report a degraded mode; this is not a communications failure), sites by mode *MASTERLINK 31, FLEXILINK 3, ISOLATED 3, FLASH 3*, and **9** alerts.
5. **Open alerts (9, 9 unacknowledged)**: three `MODE_CHANGE` alerts with detail `FLASH` in red (CRITICAL), six with `ISOLATED` or `FLEXILINK` (WARN).
6. Set **Mode** to *Degraded only*: "9 of 120 sites shown". The **Table** tab now lists just those nine intersections, with their street names and modes as text: the operator's work list.

### 7. Where the injection entered the system

The injection is not a shortcut into the database. It publishes the same Avro `ControllerEvent` a field controller would send, so it follows the production path:

```mermaid
flowchart LR
  S[demo_signal_injection.sh] --> T[e2e/tools/inject-modes.mjs]
  T -->|Avro ControllerEvent, key siteId| K[(Kafka topic scats-demo.controller-event.v1)]
  K --> P[status-processor, Kafka Streams]
  P -->|one transaction: site_status, alert, processed_event| DB[(PostgreSQL)]
  DB --> A[site-api]
  A -->|polled every 10 s| U[Web UI]
  P -->|metrics| PR[Prometheus] --> G[Grafana]
```

The status processor drops a repeated `eventId` (`processed_event`), ignores an event older than the site's last one (late-event guard), updates `site_status`, and opens or closes the `MODE_CHANGE` alert in the same transaction.

**a) The events on the Kafka topic.** The values are binary Avro, but the strings are readable:

```bash
docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh \
  --bootstrap-server localhost:9092 --topic scats-demo.controller-event.v1 \
  --from-beginning --timeout-ms 5000 --property print.key=true \
  | LC_ALL=C tr -c '[:print:]\n' '.' | tail -n 9
```

```text
R02-S019......Hc67594d8-d02e-4b06-88a7-108ab1e6470c.R02-S019.R02.....h.....h..MODE_CHANGE..FLASH.Rdemo injection (demo_signal_injection.sh)
```

The key is the site ID (per-site ordering); then the event ID, site, region, type, the new mode and the detail written by the script.

**b) The state in PostgreSQL** (`docker compose exec postgres psql -U scats_demo -d scats_demo` opens an interactive console):

```bash
docker compose exec postgres psql -U scats_demo -d scats_demo -c "
  SELECT s.site_id, s.name, st.mode, st.mode_since
  FROM site_status st JOIN site s USING (site_id)
  WHERE s.region_id = 'R02' AND st.mode <> 'MASTERLINK' ORDER BY st.mode, s.site_id;"
```

```text
 site_id  |             name              |   mode    |         mode_since
----------+-------------------------------+-----------+----------------------------
 R02-S010 | Elizabeth St & Market St      | FLASH     | 2026-12-11 03:34:11.957+00
 R02-S019 | Park St & Castlereagh St      | FLASH     | 2026-12-11 03:34:11.957+00
 ...
 R02-S006 | King St & Castlereagh St      | ISOLATED  | 2026-12-11 03:34:11.88+00
(9 rows)
```

```bash
docker compose exec postgres psql -U scats_demo -d scats_demo -c "
  SELECT site_id, type, severity, detail, opened_at, acknowledged_by
  FROM alert WHERE closed_at IS NULL ORDER BY severity, site_id;"
```

The nine open alerts: `MODE_CHANGE`, `CRITICAL` for `FLASH`, `WARN` for `ISOLATED` and `FLEXILINK`. To prove a specific Kafka event was consumed exactly once, look up its event ID from (a):

```bash
docker compose exec postgres psql -U scats_demo -d scats_demo -c "
  SELECT event_id, processed_at FROM processed_event
  WHERE event_id = 'c67594d8-d02e-4b06-88a7-108ab1e6470c';"
```

**c) Grafana.** Open http://localhost:3000 (anonymous read-only access), go to **Dashboards → John Lee SCATS Demo → Field side: consumer lag and status processing**, and set the time range to *Last 15 minutes* with a 10-second refresh:

| Panel | During the injection |
| --- | --- |
| Controller mode changes applied per minute | A spike when the 9 events are applied, and another at the restore |
| MODE_CHANGE alerts opened per minute, by severity | CRITICAL 3 and WARN 6 at the start |
| Sites not in MASTERLINK, by region and mode | Stacked bars for R02 FLASH, ISOLATED and FLEXILINK (3 each) until the restore, then empty |
| Events processed per second by type | Heartbeats, counts and cycle reports keep flowing: the field side is healthy |
| Kafka consumer lag | Stays near 0: the status processor keeps up |

The raw series are in Prometheus at http://localhost:9090, for example `scats_status_sites{region="R02"}` or `scats_status_mode_alerts_total`.

### 8. What the operator does next

While the injection is running (you have about three minutes):

1. **Acknowledge the FLASH alerts first.** In **Open alerts**, select **Acknowledge** on a `FLASH` alert, type a comment such as "Field crew dispatched", and select **Confirm acknowledge**. The alert shows **✓ Acknowledged by operator at 2:35:29 pm: Field crew dispatched** and the unacknowledged count drops. It stays open, because the site is still in FLASH. The acknowledgement is audited:

   ```bash
   docker compose exec postgres psql -U scats_demo -d scats_demo -c "
     SELECT actor_sub, action, target, detail->>'comment' AS comment, at
     FROM audit_log WHERE action = 'alert.acknowledge' ORDER BY at DESC LIMIT 3;"
   ```

   Acknowledging again (by anyone) returns the first acknowledgement and writes no second audit row.
2. **Investigate the site.** Select the site ID in the alert. **Site details** shows *FLASH since …*, a recent heartbeat (communications are fine; the controller itself is in a fault state), the approaches and detectors, and the last 48 hours of counts.
3. **Record what was done.** Under **Operator notes**, add "Crew on site, lamp replaced" and select **Add note**. The note appears with the author `operator` and the time.
4. **Work the list.** With **Mode** set to *Degraded only*, use the **Table** tab or the **Region health** row R02 to go through the remaining ISOLATED and FLEXILINK sites the same way.
5. **Watch it recover.** When the 200 seconds end, the script restores the nine sites. Within about 10 seconds the Sydney cluster is a green circle again, Region health R02 shows *MASTERLINK 40* and 0 alerts, and the alerts close. The acknowledgement and comment are kept on the closed alert:

   ```bash
   docker compose exec postgres psql -U scats_demo -d scats_demo -c "
     SELECT site_id, detail AS mode, opened_at, closed_at, acknowledged_by, ack_comment
     FROM alert WHERE type = 'MODE_CHANGE' AND acknowledged_at IS NOT NULL
     ORDER BY opened_at DESC LIMIT 3;"
   ```

Optionally, **Sign out**, sign in as `viewer` (password `E2E_VIEWER_PASSWORD`) and show that the same data is visible but the note form and **Acknowledge** buttons are not.

Manual control commands (for example putting a site into ISOLATED for maintenance, or an emergency-vehicle priority route) are not built yet; in this demo the operator monitors, investigates, records and acknowledges.

### 9. Variations and clean-up

| Command | Shows |
| --- | --- |
| `LINK_LOSS=R1 ./demo_signal_injection.sh 120 R2` | Also takes region R01's link down: about 35 seconds after its last heartbeat every R01 site falls back to FLEXILINK with a `LINK_LOST` alert, and Region health shows **LINK LOST**; it recovers on its own |
| `./demo_local.sh drill R03 60` | The link-loss drill alone, with region health printed every 5 seconds |
| `./demo_local.sh tour` | A scripted terminal tour (tokens, PostGIS queries, an insights template, the link-loss drill) |
| `./demo_signal_injection.sh restore` | Recovery after an interrupted run: every seeded site back to MASTERLINK |
| `./demo_local.sh down` | Stops everything (`WIPE=1` also deletes the database volume); `colima stop` stops the Docker VM |

## CI/CD and deployment approval

- **Every push to any branch** runs the GitHub Actions workflow of each module whose files changed (lint → unit tests → integration tests → build), plus `e2e` and `security`. Pull requests from forks also run them.
- **Deployment is a manual step.** While the repository variable `DEMO_ENABLED` is `true`, each changed module's `deploy-demo` job waits in the GitHub `demo` environment until a reviewer opens the run and chooses **Review deployments → Approve and deploy**. Nothing reaches AWS without that approval, and pull requests never deploy.
- The infrastructure itself is created by `scripts/demo-up` from an operator machine, not by CI. See [docs/deployment.md](docs/deployment.md).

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
