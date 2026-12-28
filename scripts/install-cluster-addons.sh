#!/usr/bin/env bash
# Install the in-cluster add-ons that Terraform cannot sensibly own:
#   1. AWS Load Balancer Controller  (turns the app's Ingress into an internet-facing ALB)
#   2. kube-prometheus-stack         (Prometheus, Alertmanager, Grafana) + the RepoPulse dashboard
#
# Run from a machine whose IAM identity has EKS cluster-admin access (the Terraform caller does).
# Idempotent: re-running upgrades in place. Chart versions are pinned below.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
STACK="$ROOT/infra/stack"
out() { terraform -chdir="$STACK" output -raw "$1"; }

LBC_CHART_VERSION="${LBC_CHART_VERSION:-3.8.0}"
PROM_CHART_VERSION="${PROM_CHART_VERSION:-96.11.1}"

CLUSTER="$(out cluster_name)"
REGION="$(out region)"
VPC_ID="$(out vpc_id)"
export KUBECONFIG="${KUBECONFIG:-$(mktemp -t kubeconfig.XXXXXX)}"
aws eks update-kubeconfig --region "$REGION" --name "$CLUSTER" --kubeconfig "$KUBECONFIG" >/dev/null

echo "==> Helm repositories"
helm repo add eks https://aws.github.io/eks-charts >/dev/null 2>&1 || true
helm repo add prometheus-community https://prometheus-community.github.io/helm-charts >/dev/null 2>&1 || true
helm repo update >/dev/null

echo "==> AWS Load Balancer Controller $LBC_CHART_VERSION"
helm upgrade --install aws-load-balancer-controller eks/aws-load-balancer-controller \
  --version "$LBC_CHART_VERSION" --namespace kube-system \
  --set clusterName="$CLUSTER" --set region="$REGION" --set vpcId="$VPC_ID" \
  --set serviceAccount.create=true --set serviceAccount.name=aws-load-balancer-controller \
  --set replicaCount=2 \
  --atomic --wait --timeout 5m

echo "==> kube-prometheus-stack $PROM_CHART_VERSION"
kubectl get namespace monitoring >/dev/null 2>&1 || kubectl create namespace monitoring
GRAFANA_PASSWORD="$(aws secretsmanager get-secret-value --region "$REGION" \
  --secret-id "$(out ci_secret_arn)" --query SecretString --output text \
  | python3 -c 'import sys,json; print(json.load(sys.stdin)["grafana_admin_password"])')"
ADMIN_CIDRS="$(terraform -chdir="$STACK" output -json admin_cidrs | python3 -c 'import sys,json; print(",".join(json.load(sys.stdin)))')"

# The Grafana admin password is passed on the command line to Helm only (never written to a file),
# and the public ALB in front of Grafana is restricted to the admin address.
helm upgrade --install monitoring prometheus-community/kube-prometheus-stack \
  --version "$PROM_CHART_VERSION" --namespace monitoring \
  -f "$ROOT/monitoring/values-kube-prometheus-stack.yaml" \
  --set-string grafana.adminPassword="$GRAFANA_PASSWORD" \
  --set-string "grafana.ingress.annotations.alb\.ingress\.kubernetes\.io/inbound-cidrs=${ADMIN_CIDRS}" \
  --atomic --wait --timeout 12m

echo "==> RepoPulse dashboard"
kubectl -n monitoring create configmap repo-pulse-dashboard \
  --from-file=repo-pulse.json="$ROOT/monitoring/dashboards/repo-pulse.json" \
  --dry-run=client -o yaml | kubectl apply -f - >/dev/null
kubectl -n monitoring label configmap repo-pulse-dashboard grafana_dashboard=1 --overwrite >/dev/null

echo "==> Done"
kubectl -n kube-system get deploy aws-load-balancer-controller
kubectl -n monitoring get pods
