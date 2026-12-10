#!/usr/bin/env bash
# Deploys ONE field-side service on the region gateway through SSM Run Command (no inbound access):
# up.sh pulls the tag, restarts only that container, waits for readiness and rolls back on failure.
# Usage: deploy-gateway.sh <simulator|status-processor|bridge> <tag>
set -euo pipefail
cd "$(dirname "$0")/../.."
source scripts/ci/lib.sh
svc=${1:?service}; tag=${2:?tag}
instance=$(ssm gateway/instance_id)
id=$(aws ssm send-command --instance-ids "$instance" --document-name AWS-RunShellScript \
  --parameters "commands=[\"/opt/scats-demo/up.sh $svc $tag\"]" --query Command.CommandId --output text)
for _ in $(seq 1 120); do
  status=$(aws ssm get-command-invocation --command-id "$id" --instance-id "$instance" --query Status --output text 2>/dev/null || echo Pending)
  case "$status" in Success|Failed|Cancelled|TimedOut) break;; esac
  sleep 5
done
aws ssm get-command-invocation --command-id "$id" --instance-id "$instance" --query StandardOutputContent --output text
[[ "$status" == Success ]] || { echo "gateway deploy of $svc failed ($status)" >&2; exit 1; }
