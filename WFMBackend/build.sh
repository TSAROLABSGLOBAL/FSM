#!/usr/bin/env bash
# Build WFMBackend JAR using JDK 25.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
# shellcheck source=ensure-java25.sh
source "$ROOT/scripts/ensure-java25.sh"
cd "$(dirname "$0")"
./gradlew --stop 2>/dev/null || true
exec ./gradlew bootJar -x test "$@"
