#!/usr/bin/env bash
# Store a GitHub token in Secrets Manager for Jenkins to use.
#
# By default it uses the token of your logged-in GitHub CLI (`gh auth token`). Prefer a fine-grained token
# limited to this one repository with read-only "Contents" and "Metadata" access, and pass it with
# GITHUB_TOKEN=... instead. The token is written to a mode-0600 temp file (never to the process list or
# the Terraform state) and the file is removed straight away.
#
# Usage: scripts/set-github-token.sh            # uses `gh auth token`
#        GITHUB_TOKEN=github_pat_... scripts/set-github-token.sh
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SECRET_NAME="${SECRET_NAME:-cicdeks-dev/github-token}"
REGION="$(terraform -chdir="$ROOT/infra/stack" output -raw region)"

TOKEN="${GITHUB_TOKEN:-$(gh auth token)}"
[ -n "$TOKEN" ] || { echo "No token available. Run 'gh auth login' or set GITHUB_TOKEN." >&2; exit 1; }

umask 077
TMP="$(mktemp)"
trap 'rm -f "$TMP"' EXIT
printf '%s' "$TOKEN" > "$TMP"

aws secretsmanager put-secret-value --region "$REGION" --secret-id "$SECRET_NAME" \
  --secret-string "file://$TMP" --query VersionId --output text >/dev/null
echo "Stored a ${#TOKEN}-character token in secret '$SECRET_NAME'."
