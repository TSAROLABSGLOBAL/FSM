#!/usr/bin/env bash
# Resolve PostgreSQL JDBC URL for local dev (Docker Compose or .env).
# Source: source "$(dirname "$0")/resolve-database-url.sh"; resolve_database_url

LOCAL_DATABASE_URL="${LOCAL_DATABASE_URL:-jdbc:postgresql://127.0.0.1:5432/wfm}"
LOCAL_DATABASE_USERNAME="${LOCAL_DATABASE_USERNAME:-wfm}"
LOCAL_DATABASE_PASSWORD="${LOCAL_DATABASE_PASSWORD:-wfm}"

_pg_reachable() {
  local host="${1:-127.0.0.1}"
  local port="${2:-5432}"
  if command -v nc &>/dev/null; then
    nc -z "$host" "$port" 2>/dev/null
    return
  fi
  (echo >/dev/tcp/"$host"/"$port") &>/dev/null
}

resolve_database_url() {
  export DATABASE_URL="${DATABASE_URL:-$LOCAL_DATABASE_URL}"
  export DATABASE_USERNAME="${DATABASE_USERNAME:-$LOCAL_DATABASE_USERNAME}"
  export DATABASE_PASSWORD="${DATABASE_PASSWORD:-$LOCAL_DATABASE_PASSWORD}"

  if [[ "$DATABASE_URL" == *":5432/"* ]] && ! _pg_reachable 127.0.0.1 5432; then
    echo "NOTE: PostgreSQL not reachable on 127.0.0.1:5432 — start it with:" >&2
    echo "  ./scripts/dev-up-postgres.sh" >&2
    echo "  or: docker compose up postgres -d" >&2
  fi
}
