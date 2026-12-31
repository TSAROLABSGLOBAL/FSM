#!/usr/bin/env bash
# Seed PostgreSQL with local dev sample data (Java OperationalSeedService).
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

export SEED_FORCE=true
export SKIP_SEED_IF_POPULATED=false
export SEED_DATASET="${SEED_DATASET:-All}"

# Spring AI OpenAI autoconfig requires a key even when wfm.ai.enabled=false.
# Match docker-compose / test profile so local seed works without OPENAI_API_KEY.
if [[ -z "${OPENAI_API_KEY:-}" && -z "${SPRING_AI_OPENAI_API_KEY:-}" ]]; then
  export SPRING_AUTOCONFIGURE_EXCLUDE="${SPRING_AUTOCONFIGURE_EXCLUDE:-org.springframework.ai.model.openai.autoconfigure.OpenAiChatAutoConfiguration}"
  export SPRING_AI_OPENAI_API_KEY=dummy-local-dev-key
fi
export WFM_AI_ENABLED="${WFM_AI_ENABLED:-false}"
export WFM_AI_MODE="${WFM_AI_MODE:-OFF}"

_pg_reachable() {
  if command -v nc &>/dev/null; then
    nc -z 127.0.0.1 5432 2>/dev/null
    return
  fi
  (echo >/dev/tcp/127.0.0.1/5432) &>/dev/null
}

if ! _pg_reachable; then
  echo "ERROR: PostgreSQL is not listening on 127.0.0.1:5432." >&2
  echo "  ./scripts/dev-up-postgres.sh" >&2
  exit 1
fi

JAR="build/libs/wfm-backend.jar"
echo "==> Building $JAR (ensures latest seed + Flyway schema)"
./gradlew --stop 2>/dev/null || true
./gradlew bootJar -x test -q

echo "==> Seeding PostgreSQL (profile=seed, SEED_FORCE=$SEED_FORCE, SEED_DATASET=$SEED_DATASET)"
echo "    DATABASE_URL: $DATABASE_URL"
java -jar "$JAR" --spring.profiles.active=seed

echo ""
echo "Sample logins:"
echo "  Admin:        admin / Admin@2026!"
echo "  Technicians:  see docs/seeded-technician-credentials.csv (password: \${SEEDED_TECHNICIAN_PASSWORD:-tech123})"
echo ""
echo "Restart WFMBackend if running, then refresh WFMApp /dashboard"
