#!/usr/bin/env bash
# Local Kubernetes demo: kind cluster + ingress-nginx + infra + AuditFlow chart.
# Needs docker, kind, kubectl, helm, and Ollama running on the host. UI: http://localhost:8088
set -euo pipefail
cd "$(dirname "$0")/.."
NS=auditflow

kind get clusters | grep -qx auditflow || kind create cluster --config deploy/kind/kind-config.yaml
kubectl apply -f https://raw.githubusercontent.com/kubernetes/ingress-nginx/controller-v1.14.0/deploy/static/provider/kind/deploy.yaml
kubectl -n ingress-nginx rollout status deploy/ingress-nginx-controller --timeout=180s

./mvnw -B -q -DskipTests package
for m in api-service ingest-worker; do
  docker build -q -f deploy/docker/Dockerfile --build-arg MODULE=$m -t auditflow/auditflow-$m:dev .
done
docker build -q -t auditflow/auditflow-web:dev web
for img in api-service ingest-worker web; do kind load docker-image --name auditflow auditflow/auditflow-$img:dev; done

kubectl create namespace $NS --dry-run=client -o yaml | kubectl apply -f -
kubectl -n $NS apply -f deploy/kind/infra.yaml
kubectl -n $NS rollout status statefulset/kafka statefulset/mongo statefulset/postgres --timeout=300s

helm upgrade --install auditflow deploy/helm/auditflow -n $NS -f deploy/helm/auditflow/values-kind.yaml --wait --timeout 10m
helm test auditflow -n $NS
echo "AuditFlow is up: http://localhost:8088"
