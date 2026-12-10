#!/usr/bin/env bash
# Builds the web UI, writes the demo's runtime config.json from SSM, syncs to the web bucket and
# invalidates only index.html and config.json (hashed assets are immutable).
set -euo pipefail
cd "$(dirname "$0")/../.."
source scripts/ci/lib.sh
url=$(ssm web/url); client=$(ssm web/client_id); issuer=$(ssm auth/issuer); domain=$(ssm auth/domain)
(cd web && npm ci --no-audit --no-fund >/dev/null && npm run build >/dev/null)
cat > web/dist/config.json <<JSON
{
  "siteApiUrl": "/api",
  "insightsApiUrl": "/api",
  "oidcAuthority": "$issuer",
  "oidcClientId": "$client",
  "oidcScope": "openid email scats-demo/sites:read scats-demo/insights:read scats-demo/notes:write",
  "logoutUrl": "https://$domain/logout?client_id=$client&logout_uri=$url/"
}
JSON
aws s3 sync --quiet --delete web/dist "s3://$(ssm web/bucket)/"
aws cloudfront create-invalidation --distribution-id "$(ssm web/distribution_id)" --paths /index.html /config.json >/dev/null
echo "web deployed to $url"
