#!/usr/bin/env bash
# POC acceptance script for smart scheduling / dispatch (requires dev stack on :8080)
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

echo "== Smart Scheduling POC verification =="

if ! curl -sf http://localhost:8080/actuator/health >/dev/null 2>&1; then
  echo "Backend not reachable on :8080. Run: ./scripts/dev-up.sh && ./scripts/seed-postgres.sh"
  exit 1
fi

TOKEN=$(curl -s -X POST http://localhost:8080/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"admin123"}' | python3 -c "import sys,json; print(json.load(sys.stdin).get('token',''))")

if [[ -z "$TOKEN" ]]; then
  echo "Login failed — check seeded admin credentials"
  exit 1
fi

AUTH=(-H "Authorization: Bearer $TOKEN")

echo "1. Pending dispatch queue"
curl -sf "${AUTH[@]}" http://localhost:8080/api/v1/dispatch/tasks/pending | python3 -m json.tool | head -40

echo ""
echo "2. Batch optimize (dry-run)"
curl -sf -X POST http://localhost:8080/api/v1/dispatch/optimize \
  "${AUTH[@]}" -H 'Content-Type: application/json' \
  -d '{"dryRun": true}' | python3 -m json.tool | head -40

echo ""
echo "3. Scheduling KPIs (SLA compliance)"
curl -sf "${AUTH[@]}" http://localhost:8080/api/v1/analytics/scheduling | python3 -m json.tool

echo ""
echo "4. Scheduling config (SLA hours by priority)"
curl -sf "${AUTH[@]}" http://localhost:8080/api/v1/config/scheduling | python3 -m json.tool

echo ""
echo "POC backend checks complete."
echo "WFMApp: open /operations/dispatch and /dispatch-map (npm run dev in WFMApp)"
