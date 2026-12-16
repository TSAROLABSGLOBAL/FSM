#!/usr/bin/env bash
# Gradle 9.1+ and WFMBackend require JDK 25 for build and runtime.
set -euo pipefail

REQUIRED_MAJOR="${REQUIRED_JAVA_MAJOR:-25}"

_java_home_candidates() {
  # Repo-local toolchain (Linux hosts without package-manager JDK 25)
  local script_dir root_dir
  script_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
  root_dir="$(cd "$script_dir/.." && pwd)"
  echo "$root_dir/.tools/jdk-${REQUIRED_MAJOR}"
  echo "$HOME/.tools/jdk-${REQUIRED_MAJOR}"

  local brew_prefix="${HOMEBREW_PREFIX:-}"
  if [[ -z "$brew_prefix" ]] && command -v brew &>/dev/null; then
    brew_prefix="$(brew --prefix 2>/dev/null || true)"
  fi
  if [[ -n "$brew_prefix" ]]; then
    echo "$brew_prefix/opt/openjdk@${REQUIRED_MAJOR}/libexec/openjdk.jdk/Contents/Home"
  fi
  echo "/opt/homebrew/opt/openjdk@${REQUIRED_MAJOR}/libexec/openjdk.jdk/Contents/Home"
  echo "/usr/local/opt/openjdk@${REQUIRED_MAJOR}/libexec/openjdk.jdk/Contents/Home"
  if command -v /usr/libexec/java_home &>/dev/null; then
    /usr/libexec/java_home -v "${REQUIRED_MAJOR}" 2>/dev/null || true
  fi
}

_is_jdk_home() {
  local home="$1"
  [[ -x "$home/bin/java" ]] || return 1
  "$home/bin/java" -version 2>&1 | head -1 | grep -qE "version \"${REQUIRED_MAJOR}\\."
}

ensure_java_25() {
  if [[ -n "${JAVA_HOME:-}" ]] && _is_jdk_home "$JAVA_HOME"; then
    export PATH="$JAVA_HOME/bin:$PATH"
    echo "Using JAVA_HOME=$JAVA_HOME (JDK ${REQUIRED_MAJOR})"
    return 0
  fi

  local candidate
  for candidate in $(_java_home_candidates); do
    if [[ -n "$candidate" ]] && [[ -d "$candidate" ]] && _is_jdk_home "$candidate"; then
      export JAVA_HOME="$candidate"
      export PATH="$JAVA_HOME/bin:$PATH"
      echo "Using JAVA_HOME=$JAVA_HOME"
      return 0
    fi
  done

  local ver
  ver="$(java -version 2>&1 | head -1 || true)"
  echo "ERROR: JDK ${REQUIRED_MAJOR} is required (current: $ver)" >&2
  echo "Install: brew install openjdk@${REQUIRED_MAJOR}" >&2
  echo "Then: export JAVA_HOME=\"\$(/usr/libexec/java_home -v ${REQUIRED_MAJOR})\"" >&2
  return 1
}

ensure_java_25
