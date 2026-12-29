#!/usr/bin/env bash
# Validate the Jenkins Configuration-as-Code locally, before anything is deployed.
#
# Builds the same image (pinned Jenkins + pinned plugins) as the Ansible role, feeds it the rendered
# jenkins.yaml with dummy secrets, and waits until Jenkins is up or JCasC rejects the configuration.
# This catches unknown attributes, missing plugins and bad credential/job definitions in about two
# minutes instead of a full deploy cycle.
#
# Needs Docker. Usage: scripts/validate-jenkins-config.sh
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ROLE="$ROOT/ansible/roles/jenkins_controller"
VARS="$ROOT/ansible/group_vars/all.yml"
WORK="$(mktemp -d)"
NAME="jenkins-casc-check"
trap 'docker rm -f "$NAME" >/dev/null 2>&1 || true; rm -rf "$WORK"' EXIT

var() { sed -n "s/^$1: *\"\{0,1\}\([^\"]*\)\"\{0,1\} *$/\1/p" "$VARS" | head -1; }
JENKINS_IMAGE="$(var jenkins_image)"
PM_VERSION="$(var jenkins_plugin_manager_version)"

mkdir -p "$WORK/casc"
cp "$ROLE/files/plugins.txt" "$WORK/plugins.txt"
sed -e "s|{{ jenkins_image }}|$JENKINS_IMAGE|" \
    -e "s|{{ jenkins_plugin_manager_version }}|$PM_VERSION|g" \
    "$ROLE/templates/Dockerfile.j2" > "$WORK/Dockerfile"
cp "$ROLE/templates/jenkins.yaml.j2" "$WORK/casc/jenkins.yaml"

echo "==> Building $JENKINS_IMAGE with pinned plugins"
docker build -q -t cicd-jenkins:check "$WORK" >/dev/null

echo "==> Starting Jenkins with the real configuration and dummy secrets"
docker run -d --name "$NAME" -p 18080:8080 \
  -e JENKINS_ADMIN_ID=admin -e JENKINS_ADMIN_PASSWORD=dummy-password \
  -e WEBHOOK_TOKEN=dummy-token -e SONAR_URL=http://sonar.invalid:9000 -e SONAR_TOKEN=dummy-sonar-token \
  -e JENKINS_URL=http://localhost:18080/ -e GITHUB_REPO_URL=https://github.com/mariusforreal/cicd-eks-pipeline \
  -e AWS_REGION=us-east-1 -e GITHUB_USER=octocat -e GITHUB_TOKEN=dummy-github-token \
  -v "$WORK/casc:/var/jenkins_home/casc:ro" \
  cicd-jenkins:check >/dev/null

for _ in $(seq 1 60); do
  if docker logs "$NAME" 2>&1 | grep -q "Jenkins is fully up and running"; then
    echo "==> OK: Jenkins accepted the configuration"
    docker logs "$NAME" 2>&1 | grep -i -E "WARNING.*casc|Configuration as Code" | head -5 || true
    exit 0
  fi
  if docker logs "$NAME" 2>&1 | grep -q "ConfigurationAsCodeBootFailure"; then
    echo "==> FAILED: Configuration as Code rejected the file:" >&2
    docker logs "$NAME" 2>&1 | grep -E "Exception:|Invalid|No .* found|Unknown" | sort -u | head -10 >&2
    exit 1
  fi
  sleep 5
done
echo "==> Timed out waiting for Jenkins" >&2
docker logs --tail 30 "$NAME" >&2
exit 1
