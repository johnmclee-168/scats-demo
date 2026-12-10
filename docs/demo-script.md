# Demo Script (10 minutes)

> John Lee SCATS Demo is a personal learning project using synthetic data. It is not affiliated with, endorsed by or connected to Transport for NSW. SCATS is a product of Transport for NSW.

**Before:** `scripts/demo-up` at least 30 minutes ahead (data accumulates), run `scripts/ci/deploy-glue.sh` only if the code changed, sign in once as `viewer`, open the CloudWatch dashboard in a second tab, and keep the fallback recording ready.

| Min | Show | Say (in one or two sentences) |
| --- | --- | --- |
| 0:00 | README disclaimer, `docs/architecture.md` container diagram | "A personal learning project on synthetic data, modelled on public SCATS concepts. Field side on Kafka, cloud side on AWS." |
| 1:00 | Live map in the demo URL; switch to **Table** with the keyboard | "Every status is text plus shape plus colour, and the table is a full equivalent of the map (WCAG 2.2 AA, checked by axe in CI)." |
| 2:30 | **Link-loss drill:** `scripts/drill-link-loss R03 60` (or SSM command); filter Region R03 | "Heartbeats stop; within 35 seconds the 40 sites fall back to FLEXILINK, the alert is announced, and they recover by themselves. Late counts are merged, never doubled." |
| 4:30 | Insights: run T1 (most congested sites) through the UI or `curl` | "Fixed templates only: values go to Athena as execution parameters, inside a workgroup capped at 100 MB per query." |
| 5:30 | **Replay:** explain `scripts/drill-replay` and show the E2E-13 result | "Rewinding two hours of events and re-sending them leaves the curated totals unchanged: at-least-once delivery with idempotent consumers and Iceberg MERGE." |
| 7:00 | GitHub Actions: a module workflow and the test reports | "Each module builds, tests and deploys on its own, with coverage gates, CodeQL, and automatic rollback on ECS and the gateway." |
| 8:30 | `docs/deployment.md` cost table and the spend log; `scripts/demo-down` | "About fifteen cents an hour while up, budgets at 50/75/90 percent of USD 100, and one command to tear it all down." |
| 9:30 | Questions | — |

**Fallback if the network fails:** a 3-minute screen recording of the same flow (record it after the first successful `demo-up`; keep it locally, do not commit it) and screenshots of the map, table, alert and Athena result in `docs/` of a private branch.
