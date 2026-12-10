#!/usr/bin/env bash
# Replay drill on the region gateway (FR-12, E2E-13): rewinds the bridge's consumer group by N hours
# and restarts it, so events are re-sent to Kinesis. Downstream dedupe (eventId) and Iceberg MERGE
# must keep curated totals unchanged. Usage: replay-bridge.sh [hours, default 2]
set -euo pipefail
hours="${1:-2}"
cd /opt/scats-demo
since=$(date -u -d "-${hours} hours" +%Y-%m-%dT%H:%M:%S.000)
docker compose stop bridge
docker compose exec -T kafka /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server kafka:19092 \
  --group bridge --all-topics --reset-offsets --to-datetime "$since" --execute
docker compose start bridge
echo "bridge rewound to $since and restarted"
