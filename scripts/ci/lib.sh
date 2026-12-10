# Shared helpers for the deploy scripts (sourced). Region is fixed to Sydney (CLAUDE.md).
export AWS_REGION=ap-southeast-2 AWS_DEFAULT_REGION=ap-southeast-2
PREFIX=${PREFIX:-scats-demo-demo}
ssm() { aws ssm get-parameter --name "/$PREFIX/$1" --query Parameter.Value --output text; }
registry() { echo "$(aws sts get-caller-identity --query Account --output text).dkr.ecr.$AWS_REGION.amazonaws.com"; }
