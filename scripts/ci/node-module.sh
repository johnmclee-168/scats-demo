#!/usr/bin/env bash
# Local/CI parity for a Node.js module (web, e2e): scripts/ci/node-module.sh <dir> <lint|unit|build>
set -euo pipefail
cd "$(dirname "$0")/../../${1:?dir}"
case "${2:?step}" in
  lint)  npm run lint && npm run typecheck ;;
  unit)  if npm run | grep -q "test:unit"; then npm run test:unit; else npm test; fi ;;
  build) if npm run | grep -qE "^  build"; then npm run build; else echo "no build step"; fi ;;
  *) echo "unknown step" >&2; exit 2 ;;
esac
