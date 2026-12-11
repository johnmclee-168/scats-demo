# ADR-009: AWS demo hosting

- **Status:** Accepted (2026-12-10)
- **Related:** FR-13, NFR-05, NFR-07, NFR-08, ADR-001, ADR-002

## Context

The end goal is a working demonstration in AWS, reachable over HTTPS, that can be stood up before a demo and torn down after it. Constraints:
- **USD $100 total spend** for the whole project, and under USD $0.20 an hour while up;
- **Region `ap-southeast-2`** (Sydney);
- the demo must show realistic, defensible choices, not the cheapest toy.

## Decision

| Concern | Choice |
| --- | --- |
| Web UI | S3 (private) + **CloudFront** with origin access control; `PriceClass_All` for Australian edges; default CloudFront certificate (HTTPS without a domain) |
| APIs | **ECS Fargate** (ARM64, 0.25 vCPU / 0.5 GB, 1 task per service) behind one **ALB**. CloudFront routes `/api/*` to the ALB. The ALB accepts only the CloudFront origin prefix list plus a secret origin header. |
| Database | **RDS PostgreSQL 16 `db.t4g.micro`**, single-AZ, 20 GB gp3, private subnets (ADR-002) |
| Field side | **One EC2 `t4g.small` "region gateway"** running Docker Compose: Kafka, simulator, status processor, bridge. No inbound SSH; access through SSM Session Manager. |
| Data lake | Kinesis (provisioned, **1 shard**), Firehose, S3, Glue (Flex, minimum workers, manual triggers), Athena (workgroup with a 100 MB scan limit) |
| Identity | **Cognito** user pool with `viewer`, `operator` and `admin` groups, and resource-server scopes |
| Secrets | **SSM Parameter Store SecureString** (free tier) |
| Encryption | **AWS-managed KMS keys** |
| Network | One VPC, two AZs, public subnets for the ALB, gateway and Fargate tasks (tight security groups), private subnets for RDS, an S3 gateway endpoint. **No NAT gateway.** |
| Images | ECR (keep the last 3), images tagged with the git SHA, promoted unchanged |
| Infrastructure as code | Terraform, with state split per component, in an S3 backend with locking |
| Lifecycle | `scripts/demo-up` / `scripts/demo-down`; nothing billable between sessions |

## Options considered

| Option | Why not (for this demo) |
| --- | --- |
| EKS | The control plane alone costs about USD $0.10 an hour, half the hourly budget. Kubernetes skills are shown locally with `kind` (optional STAGE). |
| Lambda for the APIs | Spring Boot cold starts would hurt the live demo. Fargate is closer to how long-running APIs are usually run. |
| MSK for Kafka | Cluster-hour pricing breaks the USD $100 cap (ADR-001). |
| Fargate tasks in private subnets with a NAT gateway | The NAT gateway costs more than the rest of the demo. Interface endpoints for ECR, logs and SSM would also cost about USD $0.01+ an hour each. |
| Aurora Serverless v2 | Its minimum capacity costs more than `db.t4g.micro`. |
| App Runner | Simpler, but hides the networking and load-balancing decisions the demo should show. |

## Consequences

- **Good:**
  - Every choice is a common production pattern, scaled down.
  - Estimated cost is about USD $0.15 an hour while up (see [deployment.md](../deployment.md)).
- **Bad:**
  - **Public IPv4 addresses** on the ALB, gateway and tasks cost about USD $0.005 an hour each. That's accepted instead of a NAT gateway.
  - **No high availability:** single-AZ RDS, one task per service and one gateway. `deployment.md` describes the HA version (Multi-AZ RDS, 2+ tasks, two gateways) and its cost.
  - **No custom domain;** the CloudFront default domain is used.

## Revisit when

- The demo needs to stay up for long periods. Then reconsider App Runner, or scheduled scale-to-zero of the ECS services and RDS stop/start.
