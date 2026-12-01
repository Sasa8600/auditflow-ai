#!/usr/bin/env bash
# Uploads the sample invoices, waits until they are indexed, runs the golden set and
# fails when a score is under its threshold. Usage: scripts/run-evals.sh [base-url] [judge]
set -euo pipefail

BASE=${1:-http://localhost:8080}
JUDGE=${2:-false}
SAMPLES=$(dirname "$0")/../deploy/samples/invoices
MIN_ROUTING=${MIN_ROUTING:-0.75}
MIN_FACT_RECALL=${MIN_FACT_RECALL:-0.70}
MIN_CITATION=${MIN_CITATION:-0.80}

for _ in $(seq 1 60); do
  curl -fs "$BASE/actuator/health" > /dev/null && break
  sleep 5
done

ids=()
for f in "$SAMPLES"/*.xml; do
  id=$(curl -fs -F "file=@$f;type=application/xml" -H "Idempotency-Key: eval-$(basename "$f")" \
    "$BASE/api/v1/documents" | jq -r .documentId)
  ids+=("$id")
done

for id in "${ids[@]}"; do
  for _ in $(seq 1 120); do
    status=$(curl -fs "$BASE/api/v1/documents/$id" | jq -r .status)
    [[ "$status" == "INDEXED" ]] && break
    [[ "$status" == "FAILED" ]] && { echo "document $id failed" >&2; exit 1; }
    sleep 5
  done
done

run=$(curl -fs -X POST --max-time 1800 "$BASE/api/v1/evals/run?judge=$JUDGE")
echo "$run"
echo "$run" | jq -e --argjson r "$MIN_ROUTING" --argjson f "$MIN_FACT_RECALL" --argjson c "$MIN_CITATION" \
  '.scores.routingAccuracy >= $r and .scores.factRecall >= $f and .scores.citationRate >= $c' > /dev/null \
  || { echo "evaluation scores under threshold" >&2; exit 1; }
