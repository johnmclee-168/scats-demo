#!/usr/bin/env bash
# Deploys ONE API service on ECS at an image tag: new task definition revision with only that
# container's image changed -> update the service -> wait until stable -> check readiness through
# CloudFront. On failure, rolls the service back to the previous task definition.
# Usage: deploy-ecs.sh <site-api|insights-api> <tag>
set -euo pipefail
cd "$(dirname "$0")/../.."
source scripts/ci/lib.sh
svc=${1:?service}; tag=${2:?tag}
cluster=$(ssm apps/cluster_name)
image="$(registry)/scats-demo/$svc:$tag"
current=$(aws ecs describe-services --cluster "$cluster" --services "$svc" --query 'services[0].taskDefinition' --output text)
aws ecs describe-task-definition --task-definition "$current" --query taskDefinition --output json > /tmp/taskdef.json
python3 - "$svc" "$image" <<'PY'
import json, sys
svc, image = sys.argv[1], sys.argv[2]
td = json.load(open('/tmp/taskdef.json'))
for c in td['containerDefinitions']:
    if c['name'] == svc:
        c['image'] = image
keep = ['family', 'taskRoleArn', 'executionRoleArn', 'networkMode', 'containerDefinitions', 'requiresCompatibilities', 'cpu', 'memory', 'runtimePlatform']
json.dump({k: td[k] for k in keep if k in td}, open('/tmp/taskdef-new.json', 'w'))
PY
new=$(aws ecs register-task-definition --cli-input-json file:///tmp/taskdef-new.json --query taskDefinition.taskDefinitionArn --output text)
echo "deploying $svc: $current -> $new"
aws ecs update-service --cluster "$cluster" --service "$svc" --task-definition "$new" >/dev/null
if aws ecs wait services-stable --cluster "$cluster" --services "$svc" \
   && curl -fsS "$(ssm web/url)/api/actuator/health/readiness" >/dev/null; then
  echo "$svc deployed at $tag"
else
  echo "$svc did not become healthy; rolling back to $current" >&2
  aws ecs update-service --cluster "$cluster" --service "$svc" --task-definition "$current" >/dev/null
  aws ecs wait services-stable --cluster "$cluster" --services "$svc"
  exit 1
fi
