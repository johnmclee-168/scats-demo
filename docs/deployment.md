# Deployment (draft)

> John Lee SCATS Demo is a personal learning project using synthetic data. It is not affiliated with, endorsed by or connected to Transport for NSW. SCATS is a product of Transport for NSW.

**Status: implemented in STAGE `deploy-demo` (Terraform + scripts + workflows), not yet applied.** The measured cost and the spend log are filled in after the first `scripts/demo-up`. The decisions behind it are in [ADR-009](adr/ADR-009-aws-demo-hosting.md).

## 1. Target architecture (AWS `demo`, `ap-southeast-2`)

```mermaid
flowchart LR
  U[Browser] -->|HTTPS| CF[CloudFront\nPriceClass_All]
  CF -->|static, OAC| S3W[(S3 web bucket)]
  CF -->|/api/*, secret origin header| ALB[ALB\nCloudFront prefix list only]
  ALB --> SA[site-api\nFargate ARM64]
  ALB --> IA[insights-api\nFargate ARM64]
  SA --> RDS[(RDS PostgreSQL 16\ndb.t4g.micro, private)]
  IA --> RDS
  IA --> ATH[Athena\n100 MB scan limit]
  U -->|login| COG[Cognito]
  subgraph GW[Region gateway EC2 t4g.small, Docker Compose]
    SIM[simulator] --> K[(Kafka)]
    K --> SP[status-processor]
    K --> BR[bridge]
  end
  SP --> RDS
  BR --> KDS[Kinesis\n1 shard] --> FH[Firehose] --> S3L[(S3 lake)]
  S3L --> GL[Glue Flex\nmanual trigger] --> S3L
  ATH --> S3L
```

## 2. Resources (sizes chosen for the USD $100 cap)

| Component | Resource | Size / setting |
| --- | --- | --- |
| Network | VPC, 2 AZs; public subnets (ALB, Fargate, gateway); private subnets (RDS); **S3 gateway endpoint** | **No NAT gateway** |
| Web | S3 (private) + CloudFront with OAC | Default certificate; `index.html` not cached, hashed assets immutable |
| APIs | ECS cluster, 2 Fargate services | ARM64, 0.25 vCPU / 0.5 GB, 1 task each |
| Load balancer | ALB | Ingress only from the CloudFront managed prefix list; secret header checked |
| Database | RDS PostgreSQL 16 + PostGIS | `db.t4g.micro`, single-AZ, 20 GB gp3, no Performance Insights |
| Gateway | EC2 | `t4g.small`, 20 GB gp3, SSM Session Manager, no inbound SSH |
| Streaming | Kinesis Data Streams | Provisioned, 1 shard, 24 h retention |
| Delivery | Firehose | 60 s / 5 MB buffer → S3 `raw/` |
| Lake | S3 buckets (`lake`, `athena-results`) | Lifecycle 7 days on `raw/`, `quarantine/`, results |
| ETL | Glue job (PySpark), Data Catalog, Schema Registry, Data Quality | 2 × G.1X, **Flex**, 10-minute timeout, manual trigger only |
| Query | Athena workgroup | 100 MB bytes-scanned limit per query; encrypted results |
| Identity | Cognito user pool | Groups `viewer`, `operator`, `admin`; resource-server scopes |
| Secrets | SSM Parameter Store SecureString | DB password, test-user passwords |
| Images | ECR, one repository per service | Lifecycle: keep the last 3 images |
| Observability | CloudWatch | ≤ 3 dashboards; log retention 3 days; no Container Insights |
| Cost guardrails | AWS Budgets | USD $100 project budget (alerts at 50/75/90% actual, 100% forecast); USD $5 daily budget |
| State | S3 bucket for Terraform state (with locking) | Created once by `infra/bootstrap/`; kept between demos |

All resources are tagged `project=scats-demo`, `env=demo`, `managed-by=terraform`, and `owner` (from tfvars, not committed). Terraform enforces the Region `ap-southeast-2` with a precondition.

## 3. Cost estimate (to verify with the AWS Pricing Calculator for `ap-southeast-2` before the first apply)

The figures below are **approximate** list prices for Sydney, used for planning only. [aws-readiness.md](aws-readiness.md) re-checks them against the AWS Price List API (2026-12-11: about USD 0.16 to 0.18 per hour, mainly because Firehose bills each record in 5 KB increments). The real numbers go into the spend log.

| Item | Basis | ≈ USD per hour while up |
| --- | --- | --- |
| ALB | Hourly charge + minimal LCU | 0.03 |
| Fargate (2 tasks, ARM64, 0.25 vCPU / 0.5 GB) | ~0.012 per task | 0.024 |
| RDS `db.t4g.micro` + 20 GB gp3 | Instance + storage | 0.028 |
| EC2 `t4g.small` + 20 GB gp3 | Instance + storage | 0.023 |
| Kinesis, 1 shard | Shard-hour; PUT units negligible | 0.018 |
| Public IPv4 (ALB × 2, gateway, 2 tasks) | ~0.005 each | 0.025 |
| CloudFront, Cognito, S3, Firehose, CloudWatch | Free tier or negligible at demo volume | ~0.005 |
| **Total while up** | | **≈ 0.15** (target < 0.20) |

| Item | Basis | ≈ USD |
| --- | --- | --- |
| Glue Flex run (2 DPU, ~3 min) | DPU-hours × Flex rate | ~0.03–0.05 per run |
| Athena | USD $5 per TB scanned; MB-scale queries | < 0.01 per session |
| Between sessions | State bucket, ECR images, small S3 data | < 1 per month |

**Planning scenario:** 10 sessions × 3 hours + 30 Glue runs + 2 months of storage ≈ **USD $8–12**. That leaves most of the USD $100 cap as margin for mistakes and the real demonstration.

**Checkpoints** (from `CLAUDE.md`): stop and ask at USD $50 and at $75 cumulative; at $90, teardown only.

## 4. Lifecycle

### Prerequisites (once)
1. AWS CLI v2, Terraform ≥ 1.10, Docker, Node.js 20+, JDK 21 (`brew install awscli terraform`).
2. A named AWS CLI profile signed in through the browser in `ap-southeast-2` (`aws configure set region ap-southeast-2 --profile <name>`, `aws login --region ap-southeast-2 --profile <name>`; `export AWS_PROFILE=<name>`). No access keys. Full steps and the verified cost estimate: [aws-readiness.md](aws-readiness.md).
3. `infra/envs/demo/demo.env` (git-ignored):
   ```bash
   OWNER=your-name
   ALERT_EMAILS=you@example.com
   GITHUB_REPOSITORY=your-user/scats-demo
   ```
4. For CI deploys: GitHub environment `demo` with required reviewers, and repository variables `DEMO_ENABLED`, `AWS_ROLE_ECR`, `AWS_ROLE_ECS`, `AWS_ROLE_GATEWAY`, `AWS_ROLE_WEB`, `AWS_ROLE_GLUE`, `AWS_ROLE_E2E` (role ARNs from the `cicd` component output).

### Scripts

| Script | Does | Notes |
| --- | --- | --- |
| `scripts/demo-up` | Shows identity, Region and cost estimate, asks for **one explicit "yes"**, then: bootstrap (state bucket + budgets, first time only) → `cicd` → push arm64 images tagged with the git SHA → `network` → `auth` → `lake` → `stream` → `glue` (+ bundle) → `athena` → `apps` → `gateway` → `web` (+ build and `config.json`) → `observability` → waits for the API services → prints the URL and the e2e exports | Idempotent; re-run to update |
| `scripts/demo-down` | Asks for "yes", then destroys `observability` → `web` → `gateway` → `apps` → `athena` → `glue` → `stream` → `lake` (unless `KEEP_LAKE=1`) → `auth` → `network`, and **lists every resource still tagged `project=scats-demo`** | Keeps the state bucket, budgets and `cicd` (ECR images, OIDC roles) |
| `scripts/ci/*.sh` | Per-module deploys used by both `demo-up` and CI: `push-image`, `deploy-ecs` (new revision → steady state → readiness → **rollback**), `deploy-gateway` (SSM → `up.sh` → readiness → **rollback**), `deploy-web`, `deploy-glue` | One implementation for local and CI |

### CI/CD
- Each module's workflow runs its CI on a push to **any branch**. Its deploy job runs only while `DEMO_ENABLED=true`, never on pull requests, and **waits for a manual approval** in the GitHub `demo` environment (Actions run → *Review deployments* → *Approve and deploy*). Once approved it pushes the module's image and deploys **only that module**. An unapproved deploy simply stays waiting and never touches AWS.
- `deploy-demo.yml` (manual) deploys every module at one commit, then runs `e2e-cloud.yml` with the `demo` suite.
- **Terraform is applied from the operator's machine by `demo-up`, not from CI**: a CI role able to create IAM roles would be the most powerful credential in the project; CI runs `fmt`, `validate` and `terraform test` only.

### Request path in AWS
Browser → CloudFront (HTTPS) → `/api/*` → ALB (CloudFront prefix list **and** `X-Origin-Verify` header, else 403) → ECS task (`server.servlet.context-path=/api`) → RDS / Athena. The CloudFront → ALB hop is HTTP because the demo has no custom domain for an ALB certificate; the data is synthetic and the hop is restricted to CloudFront's origin-facing ranges (residual risk in docs/threat-model.md).

## 5. High-availability version (described, not built)

For a production-like deployment, the changes would be:
- Multi-AZ RDS;
- at least 2 tasks per API across AZs, with autoscaling;
- two gateways with Kafka replication (or MSK);
- Kinesis on-demand or more shards;
- private subnets with NAT or interface endpoints;
- AWS WAF on CloudFront;
- a custom domain with an ACM certificate in `us-east-1`;
- longer log retention.

At list prices this would cost several times more per hour, which is why it is described here rather than built.

## 6. Spend log

| Date | Session | Hours up | Glue runs | Actual cost (Cost Explorer) | Cumulative | Notes |
| --- | --- | --- | --- | --- | --- | --- |
| — | — | — | — | — | USD $0.00 | Nothing deployed yet |
| 2026-12-11 | Bootstrap: state bucket + 2 budgets | 0 | 0 | ~USD $0 (first two budgets free; bucket holds a few KB) | USD $0.00 | Free plan, USD $100 credits; upgrading to Paid for Kinesis/Firehose |
