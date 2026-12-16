#!/usr/bin/env bash
# Stop local WFMBackend, optional Docker stack, and background frontends.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
LOG_DIR="$ROOT/.dev-logs"

export PATH="/usr/local/bin:/opt/homebrew/bin:/Applications/Docker.app/Contents/Resources/bin:$PATH"

for name in wfmbackend wfminventory wfmapp wfmmobile; do
  pidfile="$LOG_DIR/${name}.pid"
  if [[ -f "$pidfile" ]]; then
    pid=$(cat "$pidfile")
    if kill -0 "$pid" 2>/dev/null; then
      echo "Stopping $name (pid $pid)"
      # run-all-wfm.sh --background starts modules with setsid; kill the whole group.
      kill -- "-$pid" 2>/dev/null || kill "$pid" 2>/dev/null || true
    fi
    rm -f "$pidfile"
  fi
done

if command -v docker &>/dev/null && docker info &>/dev/null 2>&1; then
  echo "==> Stopping Docker Compose (postgres + optional backend)"
  docker compose down 2>/dev/null || true
fi

echo "Done."
