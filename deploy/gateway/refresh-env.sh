#!/usr/bin/env bash
# Writes /opt/scats-demo/.env from SSM parameters (SecureString decrypted with the instance role) and
# the control token file used by the drills. Re-run after rotating a secret.
set -euo pipefail
cd /opt/scats-demo
source ./gateway.conf   # NAME_PREFIX, AWS_REGION, REGISTRY, STREAM_ARN, LAKE_BUCKET, REGISTRY_NAME
p() { aws ssm get-parameter --region "$AWS_REGION" --name "/$NAME_PREFIX/$1" --with-decryption --query Parameter.Value --output text; }
umask 077
cat > .env <<ENV
AWS_REGION=$AWS_REGION
REGISTRY=$REGISTRY
DB_URL=jdbc:postgresql://$(p apps/db_address):5432/scats_demo
DB_USER=scats_demo
DB_PASSWORD=$(p apps/db-password)
KINESIS_STREAM_ARN=$STREAM_ARN
DAILY_FILE_BUCKET=$LAKE_BUCKET
GLUE_REGISTRY_NAME=$REGISTRY_NAME
CONTROL_TOKEN=$(p gateway/control-token)
ENV
mkdir -p /etc/scats-demo
p gateway/control-token > /etc/scats-demo/control-token
chmod 600 /etc/scats-demo/control-token
