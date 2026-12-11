#!/usr/bin/env bash
# John Lee SCATS Demo - inject signal operating modes into the running local demo for a set period.
#
# Picks MASTERLINK sites and sends controller MODE_CHANGE events (through Kafka, the same path the
# field uses) so FLEXILINK, ISOLATED and FLASH appear on the map and table. After the period, or on
# Ctrl-C or closing the terminal, it sends MODE_CHANGE back to MASTERLINK for exactly those sites. Synthetic data only.
# The status processor opens a MODE_CHANGE alert for each degraded site (FLASH critical, ISOLATED
# and FLEXILINK warning), shown in the web alerts panel, and closes it when the site is restored.
#
#   ./demo_signal_injection.sh [seconds] [region|all]     default: 120 s, all regions
#   ./demo_signal_injection.sh 90 R03                       only Liverpool CBD (R3 and r3 also work)
#   ./demo_signal_injection.sh restore [region|all]         recovery: set every non-MASTERLINK site of
#                                                           the seeded regions back to MASTERLINK (e.g.
#                                                           after a run was killed before it restored)
#
# Options (environment variables):
#   FLEXILINK=3 ISOLATED=3 FLASH=3   sites per mode in each region (0 to skip a mode)
#   LINK_LOSS=R01                    also take region R01's link down for the period (real link-loss
#                                    path: every MASTERLINK site there falls back to FLEXILINK with a
#                                    LINK_LOST alert ~35 s later, then recovers by itself)
#
# Needs the local stack (./demo_local.sh up). Watch it at http://localhost:5173 signed in as operator.
set -euo pipefail
cd "$(dirname "$0")"

ACTION=inject
if [[ "${1:-}" == restore ]]; then
  ACTION=restore
  shift
  set -- 120 "${1:-all}"
fi
SECONDS_UP="${1:-120}"
REGION="${2:-all}"
SITE_API=http://localhost:8081
ISSUER=http://localhost:8180/realms/scats-demo

die() { printf 'error: %s\n' "$*" >&2; exit 1; }
bold() { printf '\n\033[1m%s\033[0m\n' "$*"; }
[[ "$SECONDS_UP" =~ ^[0-9]+$ && "$SECONDS_UP" -ge 10 ]] || die "seconds must be a whole number >= 10"
command -v jq >/dev/null || die "jq not found (brew install jq)"
command -v node >/dev/null || die "node not found (brew install node)"
[[ -f .env ]] || die ".env not found; start the demo with ./demo_local.sh up"
curl -fsS "$SITE_API/actuator/health/readiness" >/dev/null 2>&1 \
  || die "the local stack is not running; start it with ./demo_local.sh up"
[[ -d e2e/node_modules ]] || (cd e2e && npm ci --silent)

token() { # real token for the operator test user (local Keycloak)
  curl -fsS "$ISSUER/protocol/openid-connect/token" \
    -d grant_type=password -d client_id=scats-demo-cli -d scope=openid -d username=operator \
    --data-urlencode "password=$(sed -n 's/^E2E_OPERATOR_PASSWORD=//p' .env)" | jq -r .access_token
}
TOKEN=$(token)
api() { curl -fsS -H "Authorization: Bearer $TOKEN" "$SITE_API$1"; }

# Accepts R1, r1, R01 or 1 for region R01; anything else must be a known region id.
normalise_region() {
  local r
  r=$(tr '[:lower:]' '[:upper:]' <<<"$1")
  if [[ "$r" =~ ^R?0*([0-9]+)$ ]]; then printf 'R%02d' "$((10#${BASH_REMATCH[1]}))"; else echo "$r"; fi
}
KNOWN=$(api /v1/regions | jq -r '.[].regionId')
check_region() {
  grep -qx "$1" <<<"$KNOWN" || die "unknown region '$1' (known: $(tr '\n' ' ' <<<"$KNOWN")or all)"
}
if [[ "$(tr '[:upper:]' '[:lower:]' <<<"$REGION")" == all ]]; then
  REGION=all
  REGIONS="$KNOWN"
else
  REGION=$(normalise_region "$REGION")
  check_region "$REGION"
  REGIONS="$REGION"
fi
if [[ -n "${LINK_LOSS:-}" ]]; then
  LINK_LOSS=$(normalise_region "$LINK_LOSS")
  check_region "$LINK_LOSS"
fi

publish() { # publish <MODE> <siteId:regionId>...
  local mode="$1"; shift
  [[ $# -gt 0 ]] || return 0
  # kafkajs 2 + Node 26 print a harmless timer warning; the partitioner notice is informational
  # (the default partitioner is murmur2, the same as the Java clients).
  (cd e2e && KAFKAJS_NO_PARTITIONER_WARNING=1 node --disable-warning=TimeoutNegativeWarning \
    tools/inject-modes.mjs "$mode" "$@") | sed 's/^/  /'
}

# Waits (up to 60 s) until every listed site reports MASTERLINK; prints how many are still pending.
wait_masterlink() {
  local pending=0 site
  for _ in $(seq 1 30); do
    pending=0
    for site in "$@"; do
      [[ "$(api "/v1/sites/$site/status" | jq -r .mode)" == MASTERLINK ]] || pending=$((pending + 1))
    done
    [[ $pending -eq 0 ]] && break
    sleep 2
  done
  echo "$pending"
}

if [[ "$ACTION" == restore ]]; then
  bold "Restoring every non-MASTERLINK site to MASTERLINK (region: $REGION)"
  targets=()
  ids=()
  for r in $REGIONS; do
    [[ "$r" =~ ^R[0-9]{2}$ ]] || continue # seeded regions only; e2e test regions clean up themselves
    while read -r id; do
      [[ -n "$id" ]] && targets+=("$id:$r") && ids+=("$id")
    done < <(api "/v1/sites?regionId=$r&limit=500" | jq -r '.items[] | select(.mode != "MASTERLINK") | .siteId')
  done
  if [[ ${#targets[@]} -eq 0 ]]; then
    echo "  nothing to restore: every site is in MASTERLINK"
    exit 0
  fi
  echo "  ${ids[*]}"
  publish MASTERLINK "${targets[@]}"
  pending=$(wait_masterlink "${ids[@]}")
  [[ "$pending" -eq 0 ]] && echo "  all ${#ids[@]} sites are back in MASTERLINK; their MODE_CHANGE alerts are closed" \
    || die "$pending site(s) not yet back in MASTERLINK; check ./demo_local.sh logs status-processor"
  exit 0
fi

# Choose distinct MASTERLINK sites per region, shuffled; each entry is "MODE siteId:regionId".
PLAN=()
for r in $REGIONS; do
  [[ -n "${LINK_LOSS:-}" && "$r" == "$LINK_LOSS" ]] && continue # that region is all FLEXILINK anyway
  pool=$(api "/v1/sites?regionId=$r&mode=MASTERLINK&limit=100" | jq -r '.items[].siteId' | sort -R)
  if [[ -z "$pool" ]]; then
    [[ "$REGION" == all ]] || die "no MASTERLINK sites in region $r to inject into"
    echo "  (skipping region $r: no MASTERLINK sites)"
    continue
  fi
  i=0
  for mode in FLEXILINK ISOLATED FLASH; do
    case $mode in FLEXILINK) n=${FLEXILINK:-3} ;; ISOLATED) n=${ISOLATED:-3} ;; FLASH) n=${FLASH:-3} ;; esac
    for site in $(sed -n "$((i + 1)),$((i + n))p" <<<"$pool"); do PLAN+=("$mode $site:$r"); done
    i=$((i + n))
  done
done
[[ ${#PLAN[@]} -gt 0 || -n "${LINK_LOSS:-}" ]] || die "nothing to inject"

sites_for() {
  local m="$1" p
  for p in "${PLAN[@]+"${PLAN[@]}"}"; do
    if [[ "$p" == "$m "* ]]; then echo "${p#* }"; fi
  done
  return 0
}

RESTORED=0
restore() {
  [[ $RESTORED == 1 ]] && return 0
  RESTORED=1
  bold "Restoring injected sites to MASTERLINK"
  local all=()
  for m in FLEXILINK ISOLATED FLASH; do while read -r s; do [[ -n "$s" ]] && all+=("$s"); done < <(sites_for $m); done
  publish MASTERLINK ${all[@]+"${all[@]}"}
  if [[ -n "${LINK_LOSS:-}" ]]; then
    curl -fsS -X POST "http://localhost:8083/control/link-restore?regionId=$LINK_LOSS" >/dev/null \
      && echo "  region $LINK_LOSS link restored (sites return to MASTERLINK on the next heartbeat)"
  fi
}
trap 'restore' EXIT
trap 'exit 130' INT TERM HUP # closing the terminal also restores the sites

bold "Injecting signal conditions for ${SECONDS_UP}s (region: $REGION)"
for m in FLEXILINK ISOLATED FLASH; do
  list=$(sites_for $m | tr '\n' ' ')
  [[ -n "$list" ]] || continue
  printf '  %-9s %s\n' "$m" "$(sed 's/:R0[0-9]//g' <<<"$list")"
  # shellcheck disable=SC2086
  publish "$m" $list
done
if [[ -n "${LINK_LOSS:-}" ]]; then
  scripts/drill-link-loss "$LINK_LOSS" "$SECONDS_UP" >/dev/null
  echo "  link-loss on region $LINK_LOSS for ${SECONDS_UP}s (FLEXILINK + alerts after ~35 s)"
fi
echo "  Watch http://localhost:5173 (Map or Table; alerts panel on the right). Ctrl-C restores early."

count() { api "/v1/sites?mode=$1&limit=500${2:+&regionId=$2}" | jq '.items | length'; }
alerts() { # open alerts (all types) in the filtered region(s)
  api "/v1/alerts?state=open" | jq --arg r "${1:-}" '[.[] | select($r == "" or (.siteId | startswith($r + "-")))] | length'
}
end=$(( $(date +%s) + SECONDS_UP ))
filter=""; [[ "$REGION" != all ]] && filter="$REGION"
while (( $(date +%s) < end )); do
  printf '  %s  MASTERLINK=%s FLEXILINK=%s ISOLATED=%s FLASH=%s  open alerts=%s  (%ss left)\n' \
    "$(date +%H:%M:%S)" "$(count MASTERLINK "$filter")" "$(count FLEXILINK "$filter")" \
    "$(count ISOLATED "$filter")" "$(count FLASH "$filter")" "$(alerts "$filter")" "$(( end - $(date +%s) ))"
  sleep 10
done

restore
# Wait until the status processor has applied the restore (normally a second or two; longer if it
# is restarting), so the final line reflects the real state.
injected=()
for m in FLEXILINK ISOLATED FLASH; do while read -r p; do [[ -n "$p" ]] && injected+=("${p%%:*}"); done < <(sites_for $m); done
pending=0
[[ ${#injected[@]} -gt 0 ]] && pending=$(wait_masterlink "${injected[@]}")
if [[ $pending -eq 0 ]]; then
  echo "  all ${#injected[@]} injected sites are back in MASTERLINK; their MODE_CHANGE alerts are closed"
else
  echo "  $pending injected site(s) not yet back in MASTERLINK; check ./demo_local.sh logs status-processor"
fi
printf '  %s  MASTERLINK=%s FLEXILINK=%s ISOLATED=%s FLASH=%s  open alerts=%s\n' "$(date +%H:%M:%S)" \
  "$(count MASTERLINK "$filter")" "$(count FLEXILINK "$filter")" "$(count ISOLATED "$filter")" \
  "$(count FLASH "$filter")" "$(alerts "$filter")"
