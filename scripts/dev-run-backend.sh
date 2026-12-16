#!/usr/bin/env bash
# Run WFMBackend on the host (no Docker). Requires PostgreSQL on localhost:5432.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT/WFMBackend"

# shellcheck source=ensure-java25.sh
source "$ROOT/scripts/ensure-java25.sh"

if [[ -f "$ROOT/.env" ]]; then
  set -a
  # shellcheck disable=SC1091
  source "$ROOT/.env"
  set +a
fi

# shellcheck source=resolve-database-url.sh
source "$ROOT/scripts/resolve-database-url.sh"
resolve_database_url

JAR="build/libs/wfm-backend.jar"
#if [[ ! -f "$JAR" ]]; then
  echo "==> Building $JAR"
  ./gradlew bootJar -x test
#fi



export SERVER_PORT="${SERVER_PORT:-8080}"

# Spring AI OpenAI autoconfig requires a key even when wfm.ai.enabled=false.
if [[ -z "${OPENAI_API_KEY:-}" && -z "${SPRING_AI_OPENAI_API_KEY:-}" ]]; then
  export SPRING_AUTOCONFIGURE_EXCLUDE="${SPRING_AUTOCONFIGURE_EXCLUDE:-org.springframework.ai.model.openai.autoconfigure.OpenAiChatAutoConfiguration}"
  export SPRING_AI_OPENAI_API_KEY=dummy-local-dev-key
fi
export WFM_AI_ENABLED="${WFM_AI_ENABLED:-false}"
export WFM_AI_MODE="${WFM_AI_MODE:-OFF}"

_pg_reachable() {
  if command -v nc &>/dev/null; then
    nc -z localhost 5432 2>/dev/null
    return
  fi
  (echo >/dev/tcp/localhost/5432) &>/dev/null
}

if ! _pg_reachable; then
  echo "ERROR: Nothing is listening on localhost:5432 (PostgreSQL)." >&2
  echo "" >&2
  echo "Start Postgres first:" >&2
  echo "  ./scripts/dev-up-postgres.sh" >&2
  exit 1
fi

echo "==> Starting WFMBackend on http://localhost:${SERVER_PORT}"
echo "    Database: $DATABASE_URL"
echo "    Stop with Ctrl+C"
exec java -jar "$JAR"
