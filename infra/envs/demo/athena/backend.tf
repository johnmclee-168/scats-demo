# Remote state for the athena component only (state split per component, CLAUDE.md "CI/CD per module").
# bucket is passed at init time: terraform init -backend-config="bucket=scats-demo-tfstate-<account>"
terraform {
  backend "s3" {
    key          = "demo/athena.tfstate"
    region       = "ap-southeast-2"
    use_lockfile = true
    encrypt      = true
  }
}
