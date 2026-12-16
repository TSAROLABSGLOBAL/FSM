#!/usr/bin/env bash
# Start local PostgreSQL + WFMBackend on the host (recommended dev path).
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
LOG_DIR="$ROOT/.dev-logs"
mkdir -p "$LOG_DIR"

"$ROOT/scripts/dev-up-postgres.sh"

if [[ -f "$ROOT/.env" ]]; then
  set -a
  # shellcheck disable=SC1091
  source "$ROOT/.env"
  set +a
fi

# shellcheck source=resolve-database-url.sh
source "$ROOT/scripts/resolve-database-url.sh"
resolve_database_url

# shellcheck source=ensure-java25.sh
source "$ROOT/scripts/ensure-java25.sh"

cd "$ROOT/WFMBackend"
JAR="build/libs/wfm-backend.jar"
if [[ ! -f "$JAR" ]]; then
  echo "==> Building $JAR"
  ./gradlew bootJar -x test -q
fi

PIDFILE="$LOG_DIR/wfmbackend.pid"
if [[ -f "$PIDFILE" ]]; then
  old_pid=$(cat "$PIDFILE")
  if kill -0 "$old_pid" 2>/dev/null; then
    echo "WFMBackend already running (pid $old_pid)"
  else
    rm -f "$PIDFILE"
  fi
fi

if [[ ! -f "$PIDFILE" ]] || ! kill -0 "$(cat "$PIDFILE")" 2>/dev/null; then
  echo "==> Starting WFMBackend (log: .dev-logs/wfmbackend.log)"
  (
    export DATABASE_URL DATABASE_USERNAME DATABASE_PASSWORD SERVER_PORT="${SERVER_PORT:-8080}"
    exec java -jar "$JAR"
  ) >"$LOG_DIR/wfmbackend.log" 2>&1 &
  echo $! >"$PIDFILE"
fi

export SERVER_PORT="${SERVER_PORT:-8080}"
echo ""
echo "Waiting for backend health..."
for i in {1..30}; do
  if curl -sf "http://localhost:${SERVER_PORT}/health" >/dev/null 2>&1; then
    echo "WFMBackend is up: http://localhost:${SERVER_PORT}"
    curl -s "http://localhost:${SERVER_PORT}/health" || true
    echo ""
    break
  fi
  sleep 2
  if [[ "$i" -eq 30 ]]; then
    echo "Backend not ready yet. Check: tail -f .dev-logs/wfmbackend.log"
  fi
done

echo ""
echo "Seed sample data: ./scripts/seed-postgres.sh"
echo ""
echo "Start frontends in separate terminals:"
echo "  WFMApp:    cd WFMApp && npm run dev          → http://localhost:3000"
echo "  WFMMobile: cd WFMMobile && npx expo start"
echo ""
echo "Open docs/local-dev-launcher.html for the full guide."
