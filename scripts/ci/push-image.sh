#!/usr/bin/env bash
# Builds one image for linux/arm64 and pushes it to ECR tagged with the git SHA (tags are immutable;
# an existing tag is skipped). Usage: push-image.sh <module> <tag>   (module: a Java service or arcgis-stub)
set -euo pipefail
cd "$(dirname "$0")/../.."
source scripts/ci/lib.sh
module=${1:?module}; tag=${2:?tag}
reg=$(registry); repo=$reg/scats-demo/$module
if aws ecr describe-images --repository-name "scats-demo/$module" --image-ids imageTag="$tag" >/dev/null 2>&1; then
  echo "$module:$tag already in ECR"; exit 0
fi
aws ecr get-login-password | docker login --username AWS --password-stdin "$reg" >/dev/null
if [[ "$module" == arcgis-stub ]]; then
  docker build --platform linux/arm64 -f docker/arcgis-stub.Dockerfile -t "$repo:$tag" .
else
  ./gradlew --no-daemon -q ":$module:bootJar"
  docker build --platform linux/arm64 -f docker/java-service.Dockerfile --build-arg "MODULE=$module" -t "$repo:$tag" "$module/build/libs"
fi
docker push "$repo:$tag"
