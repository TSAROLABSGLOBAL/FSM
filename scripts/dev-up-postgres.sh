#!/usr/bin/env bash
# Start PostgreSQL for local dev (Docker Compose).
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

export PATH="/usr/local/bin:/opt/homebrew/bin:/Applications/Docker.app/Contents/Resources/bin:$PATH"

if ! command -v docker &>/dev/null; then
  echo "ERROR: docker is required. Install Docker Desktop or use a local Postgres on :5432." >&2
  exit 1
fi

echo "==> Starting PostgreSQL (postgis/postgis:16-3.5-alpine, linux/amd64 on 127.0.0.1:5432)"
docker compose up postgres -d

echo "==> Starting PostgreSQL (wfminventory-postgres:16-alpine on 127.0.0.1:5433)"
docker compose up wfminventory-postgres -d

echo "Waiting for Postgres health..."
for i in {1..30}; do
  if docker compose exec -T postgres pg_isready -U wfm -d wfm &>/dev/null; then
    echo "PostgreSQL is ready."
    echo "  DATABASE_URL=jdbc:postgresql://127.0.0.1:5432/wfm"
    echo "  DATABASE_USERNAME=wfm"
    echo "  DATABASE_PASSWORD=wfm"
    echo ""
    break
  fi
  sleep 2
done

echo "Waiting for WFM Inventory PostgreSQL health..."
for i in {1..30}; do
  if docker compose exec -T wfminventory-postgres pg_isready -U wfminventory -d wfminventory &>/dev/null; then
    echo "WFM Inventory PostgreSQL is ready."
    echo "  DATABASE_URL=jdbc:postgresql://127.0.0.1:5433/wfminventory"
    echo "  DATABASE_USERNAME=wfminventory"
    echo "  DATABASE_PASSWORD=wfminventory"
    echo ""
    echo "Next: ./scripts/seed-postgres.sh" 
    exit 0
  fi
  sleep 2
done

echo "ERROR: Postgres did not become ready in time. Check: docker compose logs postgres" >&2
exit 1
