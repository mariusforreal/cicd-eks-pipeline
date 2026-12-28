#!/usr/bin/env bash
# Runs ON the Ansible controller instance (delivered by scripts/configure-ci.sh through SSM Run Command).
# Expects BUCKET, JENKINS_IP, REGION, BRANCH and ANSIBLE_ARGS to be exported by the caller.
set -euo pipefail
export HOME=/root DEBIAN_FRONTEND=noninteractive
cloud-init status --wait >/dev/null 2>&1 || true

apt-get update -qq
apt-get install -y -qq python3-venv python3-pip git curl unzip >/dev/null

if ! command -v session-manager-plugin >/dev/null 2>&1; then
  curl -fsSL -o /tmp/smp.deb https://s3.amazonaws.com/session-manager-downloads/plugin/latest/ubuntu_64bit/session-manager-plugin.deb
  dpkg -i /tmp/smp.deb >/dev/null
fi

REPO=/opt/cicd-eks-pipeline
if [ -d "$REPO/.git" ]; then
  git -C "$REPO" fetch -q origin
  git -C "$REPO" reset -q --hard "origin/$BRANCH"
else
  git clone -q --branch "$BRANCH" https://github.com/mariusforreal/cicd-eks-pipeline "$REPO"
fi

[ -x /opt/ansible-venv/bin/python ] || python3 -m venv /opt/ansible-venv
/opt/ansible-venv/bin/pip install -q -r "$REPO/ansible/requirements.txt"

cd "$REPO/ansible"
sed "s/REPLACED_BY_RUN_SCRIPT/${BUCKET}/" inventory/aws_ec2.yml > /tmp/aws_ec2.yml
export PATH=/opt/ansible-venv/bin:$PATH ANSIBLE_HOST_KEY_CHECKING=False ANSIBLE_FORCE_COLOR=0 AWS_DEFAULT_REGION="$REGION"
echo "== $(ansible --version | head -1) | commit $(git -C "$REPO" rev-parse --short HEAD)"

# shellcheck disable=SC2086
ansible-playbook -i /tmp/aws_ec2.yml site.yml \
  -e "jenkins_public_ip=${JENKINS_IP}" \
  -e "aws_region=${REGION}" \
  -e "github_repo_url=https://github.com/mariusforreal/cicd-eks-pipeline" \
  ${ANSIBLE_ARGS:-} 2>&1 | tee /var/log/ansible-run.log
