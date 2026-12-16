#!/usr/bin/env bash
# Record CRM → TMF697 → FSM demo video with closed captions only (no voice).
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
TOUR_DIR="$ROOT/scripts/crm-tmf697-tour"
LOG_DIR="$ROOT/.dev-logs"
OUT_DIR="$ROOT/docs/recordings/crm-tmf697-demo"

mkdir -p "$LOG_DIR" "$OUT_DIR/segments"

if ! command -v ffmpeg >/dev/null 2>&1; then
  echo "==> Installing ffmpeg"
  brew install ffmpeg
fi

wait_for_url() {
  local url="$1" label="$2" tries="${3:-60}"
  for ((i=1; i<=tries; i++)); do
    if curl -sf "$url" >/dev/null 2>&1; then return 0; fi
    sleep 2
  done
  echo "ERROR: $label not ready at $url" >&2
  return 1
}

# Postgres + WFMBackend
if ! curl -sf http://localhost:8080/actuator/health >/dev/null 2>&1; then
  echo "==> Starting Postgres + WFMBackend"
  "$ROOT/scripts/dev-up.sh"
fi
wait_for_url "http://localhost:8080/actuator/health" "WFMBackend"

if [[ -x "$ROOT/scripts/seed-postgres.sh" ]]; then
  echo "==> Seeding PostgreSQL"
  "$ROOT/scripts/seed-postgres.sh" || true
fi

# WireMock mock CRM
if ! curl -sf http://localhost:9090/__admin/health >/dev/null 2>&1; then
  echo "==> Starting WireMock mock CRM on :9090"
  docker compose --profile mocks up -d mock-gateway
fi
wait_for_url "http://localhost:9090/__admin/health" "WireMock CRM"

# WFMApp (dispatch UI for assignment segment)
if ! curl -sf http://localhost:3000/login >/dev/null 2>&1; then
  echo "==> Starting WFMApp on :3000"
  cd "$ROOT/WFMApp"
  [[ -d node_modules ]] || npm install
  nohup npm run dev >"$LOG_DIR/wfmapp-crm-demo.log" 2>&1 &
  echo $! >"$LOG_DIR/wfmapp-crm-demo.pid"
  cd "$ROOT"
fi
wait_for_url "http://localhost:3000/login" "WFMApp"

cd "$TOUR_DIR"
[[ -d node_modules ]] || npm install
npx playwright install chromium

export WFM_URL="${WFM_URL:-http://localhost:8080}"
export CRM_URL="${CRM_URL:-http://localhost:9090}"
export WFMAPP_URL="${WFMAPP_URL:-http://localhost:3000}"

echo "==> Recording demo (captions only, no narration)"
node record-crm-tmf697-demo.mjs

echo ""
echo "Share with team:"
echo "  Video: $OUT_DIR/crm-tmf697-demo.mp4"
echo "  Meta:  $OUT_DIR/demo-meta.json"
