# Threat Model

> John Lee SCATS Demo is a personal learning project using synthetic data. It is not affiliated with, endorsed by or connected to Transport for NSW. SCATS is a product of Transport for NSW.

Scope: the AWS `demo` environment (docs/deployment.md) and the local stack. Method: STRIDE per trust boundary, then a mapping to the ASD Essential Eight. Data is synthetic and contains no personal information, so the main assets are **integrity of the demo**, **the AWS account (cost)** and **credentials**.

## 1. Trust boundaries

| # | Boundary | Crossing |
| --- | --- | --- |
| B1 | Internet → CloudFront | Browsers load the UI and call `/api/*` |
| B2 | CloudFront → ALB → APIs | Origin traffic (prefix list + secret header) |
| B3 | APIs → RDS / Athena | Service roles, private subnets |
| B4 | Gateway (field side) → Kinesis / S3 / RDS | Gateway instance role |
| B5 | Operators → AWS | SSO / CI OIDC roles, SSM Session Manager |
| B6 | Browser ↔ identity provider | OIDC code + PKCE (Cognito / Keycloak) |

## 2. STRIDE

| Threat | Where | Mitigation (implemented) | Residual / next step |
| --- | --- | --- | --- |
| **S**poofing a user | B1, B6 | OIDC authorization code + PKCE; JWT signature, issuer and expiry validated by every API; no auth bypass even in tests | MFA on Cognito users for a public demo |
| Eavesdropping CloudFront → ALB | B2 | Restricted to CloudFront origin-facing ranges; synthetic data only | HTTP (no custom domain for an ALB certificate). With a domain: ACM certificate on the ALB and `https-only` origin |
| Spoofing the API origin | B2 | ALB accepts only the CloudFront managed prefix list **and** a secret origin header (E2E-17 checks direct access is rejected) | Rotate the header secret on each `demo-up` |
| **T**ampering with data via the API | B1/B2 | Writes need role + scope (notes: operator + `notes:write`; sites/regions: admin); Bean Validation; optimistic locking (`If-Match`, 412/428); audit_log in the same transaction | — |
| Tampering via SQL | B3 | Native SQL uses bound parameters only; Insights runs **fixed templates** with validated values (Athena execution parameters); no client SQL, no AI-written SQL | — |
| Tampering with events | B4 | Events only enter through Kafka on the gateway (no inbound ports); schemas enforced by the Glue Schema Registry with auto-registration off; poison messages go to the DLQ | Kafka has no TLS/auth inside the single gateway host (accepted for the demo; in production use mTLS/SASL) |
| **R**epudiation | B1/B2 | `audit_log` (actor `sub`, action, target, detail) for every user write; ALB and CloudFront access logs can be enabled | Ship audit_log to CloudWatch for tamper-evidence |
| **I**nformation disclosure | all | Synthetic data only; HTTPS everywhere; S3 private, TLS-only bucket policy, SSE; RDS private; secrets in SSM SecureString; tokens masked from logs; no secrets in git (`.gitignore`, review before commit, GitHub secret scanning) | — |
| **D**enial of service | B1/B2 | CloudFront in front; Fargate tasks are small and capped; Athena scan cutoff 100 MB/query; page-size limits (bbox area ≤ 4 sq deg, `limit` ≤ 500, Insights ranges ≤ 31 days) | AWS WAF rate rule (deferred for cost) |
| Denial of wallet | B5 | AWS Budgets (USD 100 project, USD 5 daily), no NAT/MSK, Glue manual triggers, ephemeral `demo-down`, shard/worker caps in Terraform validation | — |
| **E**levation of privilege | B5 | One least-privilege IAM role per service and per CI deploy job; GitHub OIDC (no long-lived keys); gateway has no SSH (SSM only); simulator control API is internal and token-protected | Permission boundaries and resource-level scoping on deploy roles (currently scoped by action) |

## 3. ASD Essential Eight (applied to a cloud demo)

| Strategy | How it applies here |
| --- | --- |
| Patch applications | Dependencies pinned and updated through PRs; dependency review fails on high-severity CVEs; base images rebuilt on each release |
| Patch operating systems | Fargate (AWS-patched); gateway uses the latest Amazon Linux 2023 AMI at each `demo-up`; RDS minor versions auto-applied |
| Multi-factor authentication | AWS access through SSO with MFA; Cognito MFA recommended for demo users |
| Restrict administrative privileges | Admin role only for site/region management; IAM roles per service; no root use |
| Application control | Only images built by CI from git SHAs run; no SSH; SSM documents audited |
| Restrict Microsoft Office macros | Not applicable (no Office in scope) |
| User application hardening | Strict security headers, no third-party scripts beyond the ArcGIS SDK, CSP planned on CloudFront |
| Regular backups | Terraform state versioned; RDS snapshot optional at `demo-down`; source in git; lake data is reproducible from the simulator |

## 4. Review

Re-run this review when a new boundary appears (for example a public write endpoint, real data or a third-party integration).
