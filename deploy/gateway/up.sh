#!/usr/bin/env bash
# Deploys one gateway service (or all) at the tags in versions.env, waits for its readiness, and rolls
# back to the previous tags if it does not become healthy. Used by cloud-init and by the per-module
# CI deploy jobs through SSM Run Command:  up.sh [service] [new-tag]
set -euo pipefail
cd /opt/scats-demo
source ./gateway.conf
svc="${1:-}"; tag="${2:-}"
aws ecr get-login-password --region "$AWS_REGION" | docker login --username AWS --password-stdin "${REGISTRY%%/*}" >/dev/null
cp versions.env versions.env.prev
if [[ -n "$svc" && -n "$tag" ]]; then
  var="TAG_$(echo "$svc" | tr 'a-z-' 'A-Z_')"
  sed -i "s/^${var}=.*/${var}=${tag}/" versions.env
fi
port() { case "$1" in simulator) echo 8083;; status-processor) echo 8084;; bridge) echo 8085;; esac; }
targets=(${svc:-status-processor bridge simulator})
docker compose pull "${targets[@]}" kafka kafka-init 2>/dev/null || docker compose pull "${targets[@]}"
docker compose up -d "${targets[@]}"
for t in "${targets[@]}"; do
  for _ in $(seq 1 60); do
    curl -fsS "http://127.0.0.1:$(port "$t")/actuator/health/readiness" >/dev/null 2>&1 && continue 2
    sleep 5
  done
  echo "$t did not become ready; rolling back" >&2
  cp versions.env.prev versions.env
  docker compose up -d "${targets[@]}"
  exit 1
done
echo "deployed: ${targets[*]}"; cat versions.env
