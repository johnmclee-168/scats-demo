#!/usr/bin/env bash
# Builds the Glue deployment bundle in dist/: curate.py, scats_glue.zip (the tested library) and
# the DQ ruleset. The deploy job uploads dist/ to s3://<lake>/glue/<git-sha>/.
set -euo pipefail
cd "$(dirname "$0")"
rm -rf dist && mkdir -p dist
cp jobs/curate.py dq/curated.dqdl dist/
zip -qr dist/scats_glue.zip scats_glue -x '*/__pycache__/*'
mkdir -p dist/config
python3 -c 'from scats_glue.network import snapshot_json_lines; print(snapshot_json_lines(), end="")' > dist/config/detectors.json
ls -1 dist
