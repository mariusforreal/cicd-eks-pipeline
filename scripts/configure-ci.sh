#!/usr/bin/env bash
# Configure the CI hosts with Ansible. Hosts have no SSH port: Ansible connects through AWS Systems
# Manager Session Manager, so only valid AWS credentials are needed (no keys, no bastion).
#
# Needs: ansible-core, the session-manager-plugin, and the collections in ansible/requirements.yml.
# Usage: scripts/configure-ci.sh [extra ansible-playbook args, e.g. --tags jenkins --limit role_sonarqube]
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
STACK="$ROOT/infra/stack"
ANSIBLE="${ANSIBLE_BIN:-}"   # optional: directory holding ansible-playbook

out() { terraform -chdir="$STACK" output -raw "$1"; }

BUCKET="$(out ansible_transfer_bucket)"
JENKINS_IP="$(out jenkins_public_ip)"
REGION="$(out region)"

# The inventory template carries a placeholder for the staging bucket; fill it in on a temporary copy.
INVENTORY="$(mktemp -t aws_ec2.XXXXXX.yml)"
trap 'rm -f "$INVENTORY"' EXIT
sed "s/REPLACED_BY_RUN_SCRIPT/${BUCKET}/" "$ROOT/ansible/inventory/aws_ec2.yml" > "$INVENTORY"

cd "$ROOT/ansible"
ansible-galaxy collection install -r requirements.yml -p ./collections >/dev/null

exec ${ANSIBLE:+$ANSIBLE/}ansible-playbook -i "$INVENTORY" site.yml \
  -e "jenkins_public_ip=${JENKINS_IP}" \
  -e "aws_region=${REGION}" \
  -e "github_repo_url=https://github.com/mariusforreal/cicd-eks-pipeline" \
  "$@"
