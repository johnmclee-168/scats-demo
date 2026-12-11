# AWS deployment readiness

> John Lee SCATS Demo is a personal learning project using synthetic data. It is not affiliated with, endorsed by or connected to Transport for NSW. SCATS is a product of Transport for NSW.

What has to happen, in order, to take the merged `main` (PR #1) from "runs locally" to "deployed in AWS `ap-southeast-2` and deployable from CI". Written on branch `feature/cicd` on 2026-12-11. The architecture, resource sizes and scripts are in [deployment.md](deployment.md); this page is the checklist and the cost estimate.

Nothing below has been run against AWS yet. Every step marked **approval** creates resources or costs money, and needs your explicit go-ahead first (CLAUDE.md cost rules).

## Where things stand

| Area | State |
| --- | --- |
| Application | Merged on `main`; every module builds and passes its unit, integration and local end-to-end tests |
| Terraform | Written for every component; checked with `fmt`, `validate` and `terraform test` against **mock providers only**. It has never run against a real AWS account, so the first real `plan` will probably need fixes |
| GitHub Actions on `main` | `web`, `glue`, `infra` pass. The six Java workflows (`events`, `site-api`, `insights-api`, `simulator`, `status-processor`, `bridge`) fail at start-up (see A1). CodeQL and dependency review fail on the private repository (see A2) |
| GitHub settings | No `demo` environment and no repository variables yet |
| Your machine | AWS CLI installed (`/opt/homebrew/bin/aws`); `uv` (needed by the AWS credential setup) is not installed; Terraform, Docker (Colima) and Node.js are installed |

## Phase A: make CI green (GitHub only, no AWS cost)

**Done on 2026-12-11:** the repository was made public; A1 fixed (the six Java callers grant `id-token: write` to the calling job); CodeQL has `actions: read`; the `demo` environment exists with you as required reviewer. Later the same day the workflows were changed to run on a push to any branch, so the environment now accepts deployments from any branch; every deploy still waits for your approval. A4 (the e2e workflow) is skipped for now, as agreed.

| # | Step | Detail |
| --- | --- | --- |
| A1 | **Fix the Java workflow start-up failure** | Each caller (`site-api.yml` and the other Java callers) grants only `contents: read`, but the reusable `_java-module.yml` has a `deploy-demo` job that asks for `id-token: write` (for AWS OIDC). GitHub refuses to start a called workflow that asks for more than its caller grants, even when that job would be skipped. Fix: give the calling job `permissions: { contents: read, id-token: write }`, as `web.yml` and `glue.yml` already do (both pass) |
| A2 | **Decide how to run CodeQL and dependency review** | On a private repository, dependency review returns "Forbidden" and CodeQL cannot read the workflow run ("Resource not accessible by integration"); both need GitHub Code Security, which is paid for private repositories. Options: (a) make the repository public (history scanned clean of secrets on 2026-12-11; README and UI carry the disclaimer); (b) buy GitHub Code Security; (c) keep the repository private and make these two jobs run only when the repository is public. CodeQL also needs `actions: read` in its job permissions |
| A3 | **Decide the deploy approval gate** | The design says deploy jobs wait for approval in the GitHub `demo` environment. GitHub's documentation says required reviewers are available only for public repositories on Free, Pro and Team plans, and environments in private repositories need Pro. On a private repository the gate would silently not exist (a job naming a missing environment creates it without protection). Options: (a) public repository + a `demo` environment with you as required reviewer (recommended if A2 goes public); (b) private repository: keep `DEMO_ENABLED` as the switch and make deploy jobs run only from a manual `workflow_dispatch`, never on push |
| A4 | **Confirm the e2e workflow** | `e2e.yml` (local and UI suites in the runner) has not finished a run on GitHub yet; check it passes, and note that a private repository spends your included Actions minutes |

## Phase B: supply AWS credentials (no cost)

**Done on 2026-12-11:** profile `scats-demo` (Region `ap-southeast-2`) signed in with `aws login`; the identity is the project's `AccountFullAccessRole` (an assumed role, no IAM user or access key). The Agent Toolkit for AWS is installed (skills in `~/.claude/skills`, an `aws-mcp` server in `~/.claude.json` pointed at the profile with `AWS_MCP_PROXY_PROFILES`; restart Claude Code to load it), and AWS's rules for the new AWS experience are appended to CLAUDE.md between markers.

You never give anyone an access key. The AWS CLI signs you in through the browser and keeps short-lived credentials in its own store; CI gets temporary credentials through GitHub OIDC roles that Terraform creates. Nothing secret goes into the repository, `.env`, `demo.env` or GitHub secrets.

| # | Step | Command or action |
| --- | --- | --- |
| B1 | Install `uv` (required by the AWS setup flow) | `brew install uv` |
| B2 | Pick a profile name and confirm the project Region | For example `scats-demo`. Under the new AWS experience your account belongs to a **project**; its Region is in AWS Settings, on the project's additional info tab. It must be `ap-southeast-2` (Sydney) |
| B3 | Set the Region on the profile | `aws configure set region ap-southeast-2 --profile scats-demo` |
| B4 | Sign in (browser) | `aws login --region ap-southeast-2 --profile scats-demo`. The session lasts 12 hours and renews for up to 90 days without signing in again in the browser |
| B5 | Verify | `aws sts get-caller-identity --profile scats-demo` shows the account and role ARN. Do not paste the account ID into any file |
| B6 | Use the profile for this project | `export AWS_PROFILE=scats-demo AWS_REGION=ap-southeast-2`, or put `AWS_PROFILE=scats-demo` in `infra/envs/demo/demo.env` (git-ignored) |
| B7 | Optional: let Claude Code read AWS (Agent Toolkit for AWS) | `aws configure agent-toolkit --yes --region us-east-1 --profile scats-demo` (an interactive wizard; the toolkit service lives in `us-east-1`), then add `"env": { "AWS_MCP_PROXY_PROFILES": "scats-demo" }` to the generated `aws-mcp` MCP server entry, and append the new-experience rules to CLAUDE.md between `<!-- BEGIN AWS Agent Toolkit rules -->` markers without changing existing content. This only gives Claude the same access as your profile; CLAUDE.md still requires your approval before anything is created |

## Phase C: account pre-flight (read-only, no cost)

**Results on 2026-12-11:**

- Plan: `aws freetier get-account-plan-state` reports the **Free plan**, USD $100 of credits, active until 10 June 2027.
- **Blocker: Amazon Kinesis Data Streams and Amazon Data Firehose are available only on the Paid plan** (AWS's supported-services list for the new sign-up experience). Everything else the demo uses is on the Free list: EC2, EBS, VPC, Elastic Load Balancing, ECS, ECR, RDS, Glue, Athena, Cognito, CloudFront, S3, Systems Manager, CloudWatch and CloudWatch Logs, Budgets, IAM, KMS, Resource Groups. Upgrading is account-wide and cannot be reversed; charges above the remaining credit balance are billed, and a monthly spend limit can be set in AWS Settings.
- Region: projects are assigned `us-east-2`, `eu-north-1` or `ap-southeast-2`; this project is in `ap-southeast-2` (Sydney), which every Terraform root, script and workflow enforces.
- Quotas in Sydney: 16 on-demand EC2 vCPUs (the demo needs 2) and 30 Fargate vCPUs (it needs 0.5).
- No budgets exist yet; `infra/envs/demo/demo.env` is created (git-ignored).
- `terraform plan` of the bootstrap against the real project: 6 to add (state bucket, its versioning, encryption and public-access block, and the two budgets), no errors.

| # | Step | Detail |
| --- | --- | --- |
| C1 | **Check credits and plan** | Billing console: note the remaining credit and the plan. If the account is on the AWS Free plan (credits), check that every service in the table below is available on that plan before deploying; I have not verified this |
| C2 | **Check permissions** | The identity must be able to create IAM roles and a GitHub OIDC provider, VPC, EC2, RDS, ECS, ELB, ECR, Kinesis, Firehose, Glue, Athena, Cognito, CloudFront, S3, SSM, CloudWatch and Budgets. Under the new AWS experience, confirm the project grants these (not verified) |
| C3 | **Check new-account limits** | New accounts can have low EC2 or Fargate vCPU quotas, and CloudFront can need account verification; the demo needs 2 vCPU on EC2 (one `t4g.small`) and 0.5 vCPU on Fargate |
| C4 | **Turn on Cost Explorer** | Billing console → Cost Explorer. Data takes about 24 hours to appear; the spend log needs it |
| C5 | **Create `infra/envs/demo/demo.env`** (git-ignored) | `OWNER=john-lee`, `ALERT_EMAILS=<your email>`, `GITHUB_REPOSITORY=johnmclee-168/scats-demo`, `AWS_PROFILE=scats-demo` |
| C6 | **Plan the bootstrap** | `terraform -chdir=infra/bootstrap init && terraform -chdir=infra/bootstrap plan -var owner=john-lee -var 'alert_emails=["<your email>"]'` (read-only; bootstrap keeps local state, which must not be deleted afterwards) |

## Phase D: first deployment (costs money; approval for each)

**Progress on 2026-12-11:** D1 done: the bootstrap was applied with approval (state bucket `scats-demo-tfstate-<account>`, versioned, encrypted, private; budgets `scats-demo-project-usd-100` and `scats-demo-daily-usd-5`). Its local state is in `infra/bootstrap/terraform.tfstate` (git-ignored; keep it). Decision on the Kinesis/Firehose blocker: **upgrade the account to the Paid plan and set a monthly spend limit in AWS Settings**, then continue with D2. Guidance level for AWS work: medium.

| # | Step | Cost | Detail |
| --- | --- | --- | --- |
| D1 | **Apply the bootstrap** (approval) | ~USD $0 | Creates the Terraform state bucket and the two budgets (USD $100 project, USD $5 daily). Confirm the budget e-mail subscription |
| D2 | **Plan every component** | $0 | `terraform plan` for `cicd`, `network`, `auth`, `lake`, `stream`, `glue`, `athena`, `apps`, `gateway`, `web`, `observability` against the real provider. Fix what the first real plan finds on `feature/cicd` before applying anything else |
| D3 | **Run `scripts/demo-up`** (approval) | ~$0.18/h from here | Shows identity, Region and estimate, asks for one "yes", then builds and pushes arm64 images and applies every component in order (about 20 to 30 minutes). Prints the HTTPS URL and the e2e exports |
| D4 | **Prove it works** | Glue ~$0.03/run | Open the URL and sign in (passwords: `aws ssm get-parameter --with-decryption --name /scats-demo-demo/auth/<user>-password`); run `npm run test:demo` and `npm run test:cloud` in `e2e/` |
| D5 | **Tear down** (approval) | stops the hourly cost | `scripts/demo-down`, then check the Resource Groups tag editor for `project=scats-demo` (only the state bucket, budgets, ECR and the OIDC roles should remain). Next day, record the Cost Explorer figure in the spend log ([deployment.md](deployment.md) section 6) |

## Phase E: deploy from CI (after D works once)

| # | Step | Detail |
| --- | --- | --- |
| E1 | **Repository variables** | From the `cicd` component outputs: `AWS_ROLE_ECR`, `AWS_ROLE_ECS`, `AWS_ROLE_GATEWAY`, `AWS_ROLE_WEB`, `AWS_ROLE_GLUE`, `AWS_ROLE_E2E` (role ARNs; they are not secrets, but keep them in GitHub settings rather than in files). Set `DEMO_ENABLED=true` only while the demo is up |
| E2 | **The approval gate** | As decided in A3 |
| E3 | **Deploy one module on its own** | Run `site-api` from the Actions tab; confirm the ECS service updates and that a failed health check rolls back |
| E4 | **Whole-stack run** | `deploy-demo.yml`, then `e2e-cloud.yml` |
| E5 | **Switch off** | `scripts/demo-down` and `DEMO_ENABLED=false` |

## Estimated cost

Prices are Sydney (`ap-southeast-2`) on-demand list prices taken from the AWS Price List API on 2026-12-11, applied to the sizes in the Terraform. They exclude tax and assume no free-tier or credit offsets.

### While the demo is up

| Item | Quantity (from the Terraform) | Unit price | USD per hour |
| --- | --- | --- | --- |
| Application Load Balancer | 1, plus about 0.1 LCU | $0.0252/h + $0.008 per LCU-hour | 0.026 |
| ECS Fargate, ARM64 | 2 tasks × 0.25 vCPU / 0.5 GB | $0.03885 per vCPU-hour, $0.00426 per GB-hour | 0.024 |
| RDS PostgreSQL `db.t4g.micro`, single-AZ | 1, with 20 GB gp3 | $0.025/h; $0.138 per GB-month | 0.029 |
| EC2 gateway `t4g.small` | 1, with 20 GB gp3 | $0.0212/h; $0.096 per GB-month | 0.024 |
| Public IPv4 addresses | 5 (ALB × 2, Fargate × 2, gateway) | $0.005/h each | 0.025 |
| Kinesis Data Streams, provisioned | 1 shard; about 134,000 records an hour | $0.0184 per shard-hour; $0.0195 per million PUT units | 0.021 |
| Kinesis Data Firehose | about 134,000 records an hour from Kinesis | $0.037 per GB; billed in 5 KB increments per record | up to 0.024 |
| CloudWatch | 5 alarms, 1 dashboard (free tier), about 10 to 15 custom metrics, 3-day logs | $0.30 per metric-month beyond 10 | 0.003 |
| CloudFront, Cognito, S3, SSM, AWS-managed KMS | demo traffic | free tier or negligible | 0.001 |
| **Total** | | | **about 0.16 to 0.18** |

The record rate comes from the simulator: 120 sites send a heartbeat every 5 seconds (86,400 an hour), 720 detectors send a count every minute (43,200 an hour), plus cycle reports; the bridge forwards all of them. Firehose is the most uncertain line: if each record is rounded up to 5 KB it costs about $0.024 an hour, without rounding about $0.002. Dropping heartbeats from the bridge (the lake does not use them) would cut its records by about two thirds; that is optional.

### Per use

| Item | Basis | USD |
| --- | --- | --- |
| Glue job run (Flex) | 2 G.1X workers (2 DPU) for about 3 minutes at $0.29 per DPU-hour | about 0.03 per run |
| Athena query | $5 per TB, at most 100 MB per query (workgroup limit), minimum 10 MB | under 0.001 per query |
| A short test cycle | ALB and Kinesis bill each started hour | about 0.18 for a 30-minute up-and-down |

### Between sessions (after `demo-down`)

| Item | Basis | USD per month |
| --- | --- | --- |
| ECR images | 6 repositories, last 3 images each, about 1.5 GB at $0.10 per GB-month | about 0.15 |
| S3 state and lake data | a few GB of synthetic data | under 0.10 |
| Budgets | 2 budgets | free |
| **Total** | | **under 0.50** |

### Against the USD $100 cap

| Scenario | Estimate |
| --- | --- |
| First deployment and fix session, 4 hours | about $0.75 |
| Ten 3-hour sessions, 30 Glue runs, 3 months of storage | about $7 to $8 |
| Demo left up overnight by mistake (14 hours) | about $2.50; the USD $5 daily budget alerts |
| Demo left up for 30 days | about $130: over the cap. This is why the daily budget alert and `scripts/demo-down` after every session matter |

The CLAUDE.md checkpoints still apply: stop and ask at USD $50 and $75 of cumulative spend, and only tear down at $90. GitHub Actions minutes are separate from AWS: on a private repository each full run of the workflows uses part of your included minutes.
