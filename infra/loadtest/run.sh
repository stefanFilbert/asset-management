#!/usr/bin/env bash
# Load test with 50,000 seeded assets (SRS §10 criterion 7). Needs Docker, JDK 21+ and free ports 35432, 38080,
# 38180 and 31025. Packages the API, starts its own stack, seeds, calculates one depreciation month, runs k6
# (assethub.js) and removes everything again. Results go to infra/loadtest/results/<time>/.
#
#   infra/loadtest/run.sh                 50 users for 5 minutes
#   DURATION=1m VUS=100 infra/loadtest/run.sh
set -euo pipefail
cd "$(dirname "$0")"
here=$(pwd)
backend=$(cd ../../backend && pwd)
out="$here/results/$(date +%Y%m%d-%H%M%S)"
mkdir -p "$out"
month=$(date -d "$(date +%Y-%m-01) -1 month" +%Y-%m)   # the last ended month
cleanup() {
  docker compose logs api >"$out/api.log" 2>&1 || true
  docker compose down -v >/dev/null 2>&1 || true
}
trap cleanup EXIT

echo "== Package the API"
(cd "$backend" && ./mvnw -q -B package -DskipTests)

echo "== Stack, with the API in a container (4 CPUs, 4 GB)"
docker compose up -d --build --wait

echo "== Seed 50,000 assets"
start=$(date +%s%N)
docker compose exec -T postgres psql -q -U assethub -d assethub <seed.sql
echo "seeded in $(( ($(date +%s%N) - start) / 1000000 )) ms"
docker compose exec -T postgres psql -U assethub -d assethub -tAc \
  "SELECT 'assets: ' || count(*) FROM asset UNION ALL SELECT 'employees: ' || count(*) FROM employee" | tee "$out/data.txt"

echo "== k6 (depreciation month $month)"
docker run --rm --network host --user "$(id -u)" -v "$here":/scripts:ro -v "$out":/out \
  -e DURATION="${DURATION:-5m}" -e VUS="${VUS:-50}" -e THINK="${THINK:-1}" -e MONTH="$month" \
  grafana/k6:2.3.0 run --quiet --summary-export=/out/summary.json /scripts/assethub.js 2>&1 | tee "$out/k6.txt"
status=${PIPESTATUS[0]}

echo "== Results in $out"
exit "$status"
