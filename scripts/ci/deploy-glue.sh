#!/usr/bin/env bash
# Uploads the Glue bundle to glue/<tag>/ (history) and glue/current/ (what the job runs), plus the
# seeded-network snapshot. Usage: deploy-glue.sh <tag>
set -euo pipefail
cd "$(dirname "$0")/../.."
source scripts/ci/lib.sh
tag=${1:?tag}; lake=$(ssm lake/bucket)
glue/package.sh >/dev/null
aws s3 cp --recursive --quiet glue/dist "s3://$lake/glue/$tag/"
aws s3 cp --recursive --quiet glue/dist "s3://$lake/glue/current/"
aws s3 cp --quiet glue/dist/config/detectors.json "s3://$lake/config/detectors.json"
echo "glue bundle $tag deployed"
