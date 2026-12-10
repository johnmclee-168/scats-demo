#!/usr/bin/env bash
# Local/CI parity for a Java module: scripts/ci/java-module.sh <module> <lint|unit|integration|build> [image-tag]
# The GitHub Actions jobs call exactly these steps, so every CI step can be reproduced locally.
set -euo pipefail
cd "$(dirname "$0")/../.."
module="${1:?module}"; step="${2:?step}"; tag="${3:-local}"
case "$step" in
  lint)        ./gradlew --no-daemon ":$module:spotlessCheck" ;;
  unit)        ./gradlew --no-daemon ":$module:unitTest" ;;
  integration) ./gradlew --no-daemon ":$module:integrationTest" ;;
  build)
    ./gradlew --no-daemon ":$module:bootJar"
    docker build -f docker/java-service.Dockerfile --build-arg "MODULE=$module" -t "scats-demo/$module:$tag" "$module/build/libs"
    ;;
  *) echo "unknown step: $step" >&2; exit 2 ;;
esac
