#!/usr/bin/env bash
set -euo pipefail

BASE_URL="${1:-http://localhost:8080}"
DURATION="${2:-120}"
CONCURRENCY="${3:-20}"

echo "Load test $BASE_URL pendant ${DURATION}s (concurrence $CONCURRENCY)"
end=$(( $(date +%s) + DURATION ))

worker() {
  local count=0
  while [ "$(date +%s)" -lt "$end" ]; do
    curl -s -o /dev/null "$BASE_URL/" || true
    curl -s -o /dev/null "$BASE_URL/produits" || true
    count=$((count + 2))
  done
  echo "$count"
}

export -f worker
export BASE_URL end
seq 1 "$CONCURRENCY" | xargs -P "$CONCURRENCY" -I{} bash -c 'worker'
