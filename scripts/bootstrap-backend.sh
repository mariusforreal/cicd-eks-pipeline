#!/usr/bin/env bash
# One-time setup of the Terraform remote-state backend (S3 bucket + DynamoDB lock table),
# then initialises infra/stack against it.
#
# Usage: scripts/bootstrap-backend.sh [extra terraform apply flags, e.g. -auto-approve]
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

echo "==> Creating the state bucket and lock table"
cd "$ROOT/infra/bootstrap"
terraform init -input=false
terraform apply "$@"

echo "==> Writing infra/stack/backend.hcl"
terraform output -raw backend_config > "$ROOT/infra/stack/backend.hcl"

echo "==> Initialising infra/stack with the S3 backend"
cd "$ROOT/infra/stack"
terraform init -input=false -backend-config=backend.hcl

echo
echo "Done. State will live in s3://$(terraform -chdir="$ROOT/infra/bootstrap" output -raw state_bucket)/ with DynamoDB locking."
