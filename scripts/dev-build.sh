#!/usr/bin/env bash
# Build WFMBackend and install frontend dependencies.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

echo "==> wfmIntegrated dev-build"
echo "Root: $ROOT"

if [[ ! -f .env ]] && [[ -f .env.sample ]]; then
  cp .env.sample .env
  echo "Created .env from .env.sample"
fi
if [[ ! -f WFMApp/.env.local ]] && [[ -f WFMApp/.env.local.example ]]; then
  cp WFMApp/.env.local.example WFMApp/.env.local
  echo "Created WFMApp/.env.local"
fi
if [[ ! -f WFMMobile/.env.local ]] && [[ -f WFMMobile/.env.example ]]; then
  cp WFMMobile/.env.example WFMMobile/.env.local
  echo "Created WFMMobile/.env.local"
fi

echo "==> WFMBackend (Gradle build, skip tests)"
# shellcheck source=ensure-java25.sh
source "$ROOT/scripts/ensure-java25.sh"
(cd WFMBackend && ./gradlew --stop 2>/dev/null || true && ./gradlew bootJar -x test)

echo "==> WFMApp (npm install)"
(cd WFMApp && npm install)

echo "==> WFMMobile (npm install)"
(cd WFMMobile && npm install)

echo ""
echo "Build complete. Next: ./scripts/dev-up.sh"
