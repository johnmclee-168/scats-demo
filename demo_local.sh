#!/usr/bin/env bash
# John Lee SCATS Demo - run the demo locally (synthetic data only; no AWS, costs nothing).
#
# Starts the whole stack with Docker Compose (PostGIS, Kafka, Keycloak, ArcGIS stub, site-api,
# insights-api, status-processor, simulator, web), prints the URLs and logins, and can walk through
# the demo story from docs/demo-script.md against the local stack.
#
#   ./demo_local.sh [up]            build jars + images, start the stack, wait for health, print URLs
#   ./demo_local.sh tour            guided walkthrough: regions, PostGIS queries, insights, link-loss drill
#   ./demo_local.sh drill [R02] [60]   take a region offline for N seconds and watch it fall back and recover
#   ./demo_local.sh status          container status and region health
#   ./demo_local.sh logs [service]  follow logs (all services, or one)
#   ./demo_local.sh down            stop the stack (WIPE=1 also deletes the database and landing volumes)
#
# Options (environment variables):
#   SKIP_BUILD=1      reuse the existing jars and images (faster restart)
#   OBSERVABILITY=1   also start Prometheus + Grafana (http://localhost:3000)
#   OPEN=1            open the web UI in the browser once the stack is up
#   NO_PAUSE=1        tour without "press Enter" pauses
set -euo pipefail
cd "$(dirname "$0")"

WEB=http://localhost:5173
SITE_API=http://localhost:8081
INSIGHTS_API=http://localhost:8082
SIMULATOR=http://localhost:8083
KEYCLOAK=http://localhost:8180
ISSUER=$KEYCLOAK/realms/scats-demo

bold() { printf '\n\033[1m%s\033[0m\n' "$*"; }
info() { printf '  %s\n' "$*"; }
die() { printf 'error: %s\n' "$*" >&2; exit 1; }
need() { command -v "$1" >/dev/null 2>&1 || die "$1 not found. $2"; }

compose() {
  local profiles=()
  [[ "${OBSERVABILITY:-}" == 1 ]] && profiles=(--profile observability)
  docker compose ${profiles[@]+"${profiles[@]}"} "$@"
}

# Reads one key from .env without sourcing the whole file.
env_value() { sed -n "s/^$1=//p" .env | head -1; }

preflight() {
  need docker "Install Docker (brew install colima docker docker-compose) or Docker Desktop."
  need curl "Install curl."
  need jq "Install jq (brew install jq)."
  if ! docker info >/dev/null 2>&1; then
    if command -v colima >/dev/null 2>&1; then
      bold "Starting Colima (Docker runtime)"
      colima start --vm-type vz --vz-rosetta --cpu 4 --memory 8
    else
      die "Docker is not running. Start Docker Desktop or Colima first."
    fi
  fi
  docker compose version >/dev/null 2>&1 \
    || die "docker compose plugin not found (see cliPluginsExtraDirs in ~/.docker/config.json)."
  scripts/dev-env # creates .env with random local passwords if missing
  eval "$(scripts/dev-env --exports)"
}

wait_for_keycloak_users() {
  local state
  for _ in $(seq 1 90); do
    state=$(docker compose ps -a keycloak-init --format '{{.State}} {{.ExitCode}}')
    [[ "$state" == "exited 0" ]] && return 0
    if [[ "$state" == exited* ]]; then
      docker compose logs keycloak-init
      die "keycloak-init failed"
    fi
    sleep 2
  done
  die "timed out waiting for keycloak-init"
}

# Real OAuth 2.0 token from local Keycloak (password grant on the CLI test client).
token() {
  local user="$1" pw
  pw=$(env_value "E2E_$(echo "$user" | tr '[:lower:]' '[:upper:]')_PASSWORD")
  curl -fsS "$ISSUER/protocol/openid-connect/token" \
    -d grant_type=password -d client_id=scats-demo-cli -d scope=openid \
    --data-urlencode "username=$user" --data-urlencode "password=$pw" | jq -r .access_token
}

api() { # api <token> <url> [curl args...]
  local t="$1" url="$2"; shift 2
  curl -fsS -H "Authorization: Bearer $t" "$@" "$url"
}

region_json() { api "$1" "$SITE_API/v1/regions/$2/health"; }

region_line() { # one line of region health, from region_json output on stdin
  jq -r '"\(.regionId)  link=\(.linkState)  modes=\(.sitesByMode | to_entries | map("\(.key):\(.value)") | join(" "))  openAlerts=\(.openAlerts)"'
}

jwt_claim() { # jwt_claim <token> <claim>: decode the payload (base64url) without verifying it
  jq -rR --arg c "$2" 'split(".")[1] | gsub("-";"+") | gsub("_";"/") | @base64d | fromjson | .[$c] // ""' <<<"$1"
}

pause() {
  [[ "${NO_PAUSE:-}" == 1 ]] && return 0
  read -r -p $'\n  Press Enter to continue... ' _
}

print_urls() {
  bold "John Lee SCATS Demo is running locally (synthetic data)"
  cat <<EOF
  Web UI            $WEB
  site-api          $SITE_API   (OpenAPI: $SITE_API/openapi.yaml)
  insights-api      $INSIGHTS_API
  simulator         $SIMULATOR/control/state
  status-processor  http://localhost:8084/actuator/health
  Keycloak          $KEYCLOAK   (admin console user: admin)
  ArcGIS stub       http://localhost:8090
EOF
  [[ "${OBSERVABILITY:-}" == 1 ]] && info "Grafana           http://localhost:3000   Prometheus http://localhost:9090"
  bold "Sign in to the web UI as viewer, operator or admin"
  info "Passwords are the E2E_<USER>_PASSWORD values in .env (git-ignored), e.g.:"
  info "  grep E2E_OPERATOR_PASSWORD .env"
  bold "Next"
  info "./demo_local.sh tour     guided walkthrough"
  info "./demo_local.sh drill    link-loss drill on R02 (watch the map/table, filter Region R02)"
  info "./demo_local.sh down     stop everything when finished"
}

cmd_up() {
  preflight
  if [[ "${SKIP_BUILD:-}" != 1 ]]; then
    need java "Install JDK 21 (brew install openjdk@21)."
    bold "Building service jars (Gradle bootJar)"
    ./gradlew -q bootJar
    bold "Building images and starting the stack (first run takes a few minutes)"
    compose up -d --build --wait --wait-timeout 300
  else
    bold "Starting the stack (SKIP_BUILD=1: existing images)"
    compose up -d --wait --wait-timeout 300
  fi
  wait_for_keycloak_users
  print_urls
  if [[ "${OPEN:-}" == 1 ]] && command -v open >/dev/null 2>&1; then open "$WEB"; fi
}

require_running() {
  curl -fsS "$SITE_API/actuator/health/readiness" >/dev/null 2>&1 \
    || die "the stack is not running. Start it with ./demo_local.sh up"
}

cmd_drill() {
  require_running
  local region="${1:-R02}" seconds="${2:-60}" t json flexi alerts seen_flexi=0 deadline
  t=$(token viewer)
  bold "Link-loss drill: region $region offline for ${seconds}s"
  info "Before:  $(region_json "$t" "$region" | region_line)"
  scripts/drill-link-loss "$region" "$seconds" >/dev/null
  info "Heartbeats stopped. Sites fall back to FLEXILINK ~35 s after the last heartbeat."
  info "Open $WEB, filter Region $region, and switch between Map and Table."
  deadline=$(( $(date +%s) + seconds + 120 ))
  while (( $(date +%s) < deadline )); do
    sleep 5
    json=$(region_json "$t" "$region")
    printf '  %s  %s\n' "$(date +%H:%M:%S)" "$(region_line <<<"$json")"
    flexi=$(jq -r '.sitesByMode.FLEXILINK // 0' <<<"$json")
    alerts=$(jq -r '.openAlerts' <<<"$json")
    (( flexi > 0 )) && seen_flexi=1
    if (( seen_flexi && flexi == 0 && alerts == 0 )); then
      bold "Recovered: every site back in MASTERLINK and the alerts closed (with a duration)."
      return 0
    fi
  done
  (( seen_flexi )) || die "region $region never fell back to FLEXILINK; check: ./demo_local.sh logs status-processor"
  die "region $region did not recover in time; check: ./demo_local.sh logs simulator"
}

cmd_tour() {
  require_running
  local viewer operator from to qid result
  viewer=$(token viewer)
  operator=$(token operator)

  bold "1. Real OAuth 2.0 tokens from Keycloak (scopes per role)"
  info "viewer   roles:  $(jwt_claim "$viewer" realm_access | jq -r '.roles | map(select(. == "viewer" or . == "operator" or . == "admin")) | join(" ")')"
  info "operator roles:  $(jwt_claim "$operator" realm_access | jq -r '.roles | map(select(. == "viewer" or . == "operator" or . == "admin")) | join(" ")')"
  info "scopes:          $(jwt_claim "$viewer" scope)"
  info "No token:                         HTTP $(curl -s -o /dev/null -w '%{http_code}' "$SITE_API/v1/sites")   (401 expected)"
  info "viewer adds a note:               HTTP $(curl -s -o /dev/null -w '%{http_code}' -X POST \
    -H "Authorization: Bearer $viewer" -H 'content-type: application/json' -H "Idempotency-Key: $(uuidgen)" \
    -d '{"text":"demo"}' "$SITE_API/v1/sites/R01-S001/notes")   (403 expected: notes need the operator role)"
  pause

  bold "2. Regions and their live health (status processor -> PostgreSQL -> site-api)"
  for r in $(api "$viewer" "$SITE_API/v1/regions" | jq -r '.[].regionId'); do
    info "$(region_json "$viewer" "$r" | region_line)"
  done
  pause

  bold "3. PostGIS: the 3 sites nearest Sydney Town Hall (KNN on a GiST index)"
  api "$viewer" "$SITE_API/v1/sites/nearest?lat=-33.8732&lon=151.2061&k=3" \
    | jq -r '.[] | "  \(.siteId)  \(.name)  LGA=\(.lga // "pending")  mode=\(.mode)  (\(.lat), \(.lon))"'
  info "Bounding box query: GET /v1/sites?bbox=minLon,minLat,maxLon,maxLat (keyset paged)"
  pause

  bold "4. Insights: fixed, parameterised query template T1 (most congested sites)"
  info "Locally the templates run on PostgreSQL hot data; in AWS the same templates run on Athena."
  from=$(date -u -v-1d +%F 2>/dev/null || date -u -d yesterday +%F)
  to=$(date -u +%F)
  qid=$(api "$operator" "$INSIGHTS_API/v1/insights/queries" -X POST -H 'content-type: application/json' \
    -d "{\"template\":\"T1\",\"params\":{\"from\":\"$from\",\"to\":\"$to\",\"limit\":\"5\"}}" | jq -r .queryId)
  for _ in $(seq 1 30); do
    result=$(api "$operator" "$INSIGHTS_API/v1/insights/queries/$qid")
    [[ $(jq -r .status <<<"$result") =~ SUCCEEDED|FAILED ]] && break
    sleep 1
  done
  jq -r '"  status=\(.status)", "  " + ((.columns // []) | join("  |  ")), ((.rows // [])[] | "  " + join("  |  "))' <<<"$result"
  info "Free SQL is never accepted: only template ids and typed parameters."
  pause

  bold "5. Link-loss drill (mission-critical fallback and automatic recovery)"
  cmd_drill R02 60
  pause

  bold "Also worth showing"
  info "- Web UI $WEB: map (shape + colour + text per mode), equivalent table, live alerts"
  info "- Idempotent writes: scripts/e2e-local runs E2E-05/06 (duplicates, late events, Idempotency-Key, If-Match)"
  info "- Grafana consumer lag: OBSERVABILITY=1 ./demo_local.sh up, then http://localhost:3000"
  info "- Cloud parts (Kinesis, Glue, Athena) need the AWS demo: docs/deployment.md"
}

cmd_status() {
  docker compose ps --format 'table {{.Service}}\t{{.State}}\t{{.Status}}'
  if curl -fsS "$SITE_API/actuator/health/readiness" >/dev/null 2>&1; then
    local t
    t=$(token viewer)
    bold "Region health"
    for r in $(api "$t" "$SITE_API/v1/regions" | jq -r ".[].regionId"); do info "$(region_json "$t" "$r" | region_line)"; done
  fi
}

cmd_down() {
  bold "Stopping the stack"
  if [[ "${WIPE:-}" == 1 ]]; then
    docker compose --profile observability --profile cloud down --volumes --remove-orphans
  else
    docker compose --profile observability --profile cloud down --remove-orphans
  fi
  info "Colima is left running; stop it with: colima stop"
}

case "${1:-up}" in
  up) cmd_up ;;
  tour) cmd_tour ;;
  drill) shift; cmd_drill "$@" ;;
  status) cmd_status ;;
  logs) shift; docker compose logs -f --tail 100 "$@" ;;
  down) cmd_down ;;
  -h | --help | help) sed -n '2,20p' "$0" | sed 's/^# \{0,1\}//' ;;
  *) die "unknown command '$1' (try: ./demo_local.sh help)" ;;
esac
