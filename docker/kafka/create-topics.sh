#!/bin/bash
# Creates the Kafka topics from docs/data-model.md (idempotent). Used by docker compose and the gateway.
set -euo pipefail
BOOTSTRAP="${BOOTSTRAP:-localhost:9092}"
KT=/opt/kafka/bin/kafka-topics.sh

create() { # name partitions retention_ms
  "$KT" --bootstrap-server "$BOOTSTRAP" --create --if-not-exists --topic "$1" \
    --partitions "$2" --replication-factor 1 --config "retention.ms=$3"
}

DAY=86400000
create scats-demo.detector-count.v1   6 $((7 * DAY))
create scats-demo.cycle-report.v1     6 $((7 * DAY))
create scats-demo.controller-event.v1 6 $((7 * DAY))
create scats-demo.heartbeat.v1        6 $((1 * DAY))
create scats-demo.dlq.v1              1 $((7 * DAY))
"$KT" --bootstrap-server "$BOOTSTRAP" --list
