#!/usr/bin/env bash
# Lint the Jenkinsfile with Jenkins' own declarative-pipeline validator before pushing.
# Needs the Jenkins controller to be reachable (it uses the controller's /pipeline-model-converter).
#
# Usage: scripts/lint-jenkinsfile.sh
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
STACK="$ROOT/infra/stack"

JURL="$(terraform -chdir="$STACK" output -raw jenkins_url)"
SECRET_ARN="$(terraform -chdir="$STACK" output -raw ci_secret_arn)"
JPW="$(aws secretsmanager get-secret-value --secret-id "$SECRET_ARN" --query SecretString --output text \
  | python3 -c 'import sys,json; print(json.load(sys.stdin)["jenkins_admin_password"])')"

COOKIES="$(mktemp)"; trap 'rm -f "$COOKIES"' EXIT
CRUMB="$(curl -s -u "admin:$JPW" -c "$COOKIES" "$JURL/crumbIssuer/api/json" \
  | python3 -c 'import sys,json; d=json.load(sys.stdin); print(d["crumbRequestField"]+":"+d["crumb"])')"

RESULT="$(curl -s -u "admin:$JPW" -b "$COOKIES" -H "$CRUMB" -X POST \
  -F "jenkinsfile=<$ROOT/Jenkinsfile" "$JURL/pipeline-model-converter/validate")"
echo "$RESULT"
echo "$RESULT" | grep -q "successfully validated"
