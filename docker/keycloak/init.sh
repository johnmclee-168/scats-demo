#!/bin/bash
# Configures the local Keycloak realm after import (idempotent):
# - client scopes sites:read, insights:read, notes:write, priority:write as default scopes of the clients;
# - test users viewer, operator, admin with passwords from the environment (.env, never committed).
# Pure bash on purpose: the Keycloak image has no awk or grep.
set -euo pipefail
KC=/opt/keycloak/bin/kcadm.sh
R=scats-demo

$KC config credentials --server http://keycloak:8080 --realm master --user admin --password "$KC_ADMIN_PASSWORD"

find_id() { # resource name field value -> id
  local id name
  while IFS=, read -r id name; do
    if [[ "$name" == "$3" ]]; then echo "$id"; return; fi
  done < <($KC get "$1" -r "$R" --fields "id,$2" --format csv --noquotes)
}

for scope in sites:read insights:read notes:write priority:write; do
  sid=$(find_id client-scopes name "$scope")
  if [[ -z "$sid" ]]; then
    sid=$($KC create client-scopes -r "$R" -s name="$scope" -s protocol=openid-connect \
      -s 'attributes."include.in.token.scope"=true' -s 'attributes."display.on.consent.screen"=false' -i)
  fi
  for client in scats-demo-web scats-demo-cli; do
    cid=$(find_id clients clientId "$client")
    $KC update "clients/$cid/default-client-scopes/$sid" -r "$R"
  done
done

for user in viewer operator admin; do
  var="E2E_${user^^}_PASSWORD"
  if [[ -z "$(find_id users username "$user")" ]]; then
    $KC create users -r "$R" -s username="$user" -s enabled=true -s emailVerified=true \
      -s email="$user@example.test" -s firstName="$user" -s lastName=Demo
  fi
  $KC set-password -r "$R" --username "$user" --new-password "${!var}"
  $KC add-roles -r "$R" --uusername "$user" --rolename "$user"
done
echo "keycloak-init: realm $R configured"
