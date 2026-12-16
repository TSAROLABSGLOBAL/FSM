#!/usr/bin/env bash
# Start Docker backend, then WFMApp and WFMMobile in background (macOS/Linux).
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
LOG_DIR="$ROOT/.dev-logs"
mkdir -p "$LOG_DIR"

"$ROOT/scripts/dev-up.sh"

echo "==> Starting WFMApp (background, log: .dev-logs/wfmapp.log)"
(
  cd WFMApp
  [[ -f .env.local ]] || cp .env.local.example .env.local
  npm run dev
) >"$LOG_DIR/wfmapp.log" 2>&1 &
echo $! >"$LOG_DIR/wfmapp.pid"

echo "==> Starting WFMMobile / Expo (background, log: .dev-logs/wfmmobile.log)"
(
  cd WFMMobile
  [[ -f .env.local ]] || cp .env.example .env.local
  npx expo start
) >"$LOG_DIR/wfmmobile.log" 2>&1 &
echo $! >"$LOG_DIR/wfmmobile.pid"

echo ""
echo "Processes started. Logs in .dev-logs/"
echo "  tail -f .dev-logs/wfmapp.log"
echo "  tail -f .dev-logs/wfmmobile.log"
echo ""
echo "Stop: ./scripts/dev-down.sh"
echo "WFMApp:  http://localhost:3000 (when Next is ready)"
echo "Expo:    scan QR in terminal or open Expo DevTools URL from log"
