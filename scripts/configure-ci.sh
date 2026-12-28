#!/usr/bin/env bash
# Configure the CI hosts with Ansible, run FROM the Ansible controller instance.
#
# The controller sits inside the VPC, uses its instance role for AWS access and reaches the other hosts
# over SSM Session Manager (no SSH port is open anywhere). This script only tells the controller what to
# do (through SSM Run Command), so nothing about your laptop's Python or Ansible setup matters.
#
# The controller clones this repository from GitHub, so push your changes first.
# Usage: scripts/configure-ci.sh [extra ansible-playbook args, e.g. --limit role_sonarqube]
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
STACK="$ROOT/infra/stack"
BRANCH="${BRANCH:-main}"
ANSIBLE_ARGS="$*"

out() { terraform -chdir="$STACK" output -raw "$1"; }

CONTROLLER_ID="$(terraform -chdir="$STACK" output -json instance_ids | python3 -c 'import sys,json; print(json.load(sys.stdin)["ansible"])')"
BUCKET="$(out ansible_transfer_bucket)"
JENKINS_IP="$(out jenkins_public_ip)"
REGION="$(out region)"

if [ -n "$(git -C "$ROOT" status --porcelain)" ] || [ -n "$(git -C "$ROOT" log "origin/$BRANCH..HEAD" --oneline 2>/dev/null)" ]; then
  echo "warning: you have uncommitted or unpushed changes; the controller runs what is on GitHub ($BRANCH)." >&2
fi

REMOTE="$ROOT/scripts/remote-ansible-run.sh"
PARAMS="$(mktemp -t ssm-params.XXXXXX)"
trap 'rm -f "$PARAMS"' EXIT

BUCKET="$BUCKET" JENKINS_IP="$JENKINS_IP" REGION="$REGION" BRANCH="$BRANCH" ANSIBLE_ARGS="$ANSIBLE_ARGS" \
REMOTE="$REMOTE" python3 - "$PARAMS" <<'PY'
import json, os, shlex, sys
header = "".join(f"export {k}={shlex.quote(os.environ[k])}\n"
                 for k in ("BUCKET", "JENKINS_IP", "REGION", "BRANCH", "ANSIBLE_ARGS"))
body = open(os.environ["REMOTE"]).read()
# AWS-RunShellScript executes with /bin/sh (dash on Ubuntu), which has no `pipefail`. Hand the real
# script to bash through a quoted heredoc so it runs exactly as written.
script = header + "cat > /tmp/remote-ansible-run.sh <<'REMOTE_EOF'\n" + body + "REMOTE_EOF\nexec bash /tmp/remote-ansible-run.sh\n"
json.dump({"commands": [script], "executionTimeout": ["3600"]}, open(sys.argv[1], "w"))
PY

CMD_ID="$(aws ssm send-command --region "$REGION" --instance-ids "$CONTROLLER_ID" \
  --document-name AWS-RunShellScript --comment "configure CI hosts" \
  --parameters "file://$PARAMS" --query Command.CommandId --output text)"
echo "SSM command: $CMD_ID (controller $CONTROLLER_ID)"

while :; do
  STATUS="$(aws ssm get-command-invocation --region "$REGION" --command-id "$CMD_ID" --instance-id "$CONTROLLER_ID" \
    --query Status --output text 2>/dev/null || echo Pending)"
  case "$STATUS" in
    Success|Failed|Cancelled|TimedOut) break ;;
  esac
  sleep 15
done

aws ssm get-command-invocation --region "$REGION" --command-id "$CMD_ID" --instance-id "$CONTROLLER_ID" \
  --query '[StandardOutputContent,StandardErrorContent]' --output text | tail -n 120
echo "Result: $STATUS"
[ "$STATUS" = "Success" ]
