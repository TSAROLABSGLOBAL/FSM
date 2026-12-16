#!/usr/bin/env bash
###############################################################################
# run-all-wfm.sh
#
# Single-file launcher for ALL WFM modules on Linux (Linux port of run-all-fsm.sh).
#
# What it does (in order):
#   1. Ensures the Docker engine (systemd service) is running.
#   2. Stops any running containers and removes Docker volumes (clean slate).
#   3. Starts PostgreSQL for backend (:5432) and inventory (:5433).
#   4. Seeds the database (./scripts/seed-postgres.sh).
#   5. Starts each module in its own gnome-terminal window (or in the
#      background with logs in .dev-logs/ when --background is used):
#        - Backend    : JDK 25 -> ./scripts/dev-run-backend.sh      (:8080)
#        - Inventory  : ./gradlew bootRun                          (:7001)
#        - Frontend   : npm run build -> npm run start             (:3000)
#        - Mobile     : npx expo start --clear (press 'a' for Android)
#
# Usage (from the repo root):
#     ./run-all-wfm.sh                 # run everything
#     ./run-all-wfm.sh --no-mobile     # skip the mobile app
#     ./run-all-wfm.sh --no-docker     # assume Docker/Postgres already running
#     ./run-all-wfm.sh --keep-data     # do not wipe Docker volumes
#     ./run-all-wfm.sh --background    # no windows; log to .dev-logs/*.log
#     ./run-all-wfm.sh --help
#
# Other skip flags: --no-backend, --no-inventory, --no-frontend.
# Stop background modules + Postgres later with: ./scripts/dev-down.sh
###############################################################################
set -uo pipefail

# ----------------------------------------------------------------------------
# Configuration (auto-detected, override via environment if needed)
# ----------------------------------------------------------------------------
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
LOG_DIR="$ROOT/.dev-logs"
LAUNCHER_DIR="$LOG_DIR/launchers"

# Repo-local toolchains (used when not already on PATH).
NODE_HOME="${NODE_HOME:-$ROOT/.tools/node-20}"
ANDROID_SDK_DIR="${ANDROID_SDK_DIR:-$ROOT/.tools/android-sdk}"

# Terminal emulator used for module windows.
TERMINAL_CMD="${TERMINAL_CMD:-gnome-terminal}"

# How long to wait for Docker to become ready (seconds).
DOCKER_WAIT_SECONDS="${DOCKER_WAIT_SECONDS:-120}"

# Feature toggles (flags below can turn these off).
RUN_DOCKER=1
WIPE_VOLUMES=1
RUN_BACKEND=1
RUN_INVENTORY=1
RUN_FRONTEND=1
RUN_MOBILE=1
BACKGROUND=0

# ----------------------------------------------------------------------------
# Colors / logging
# ----------------------------------------------------------------------------
if [[ -t 1 ]]; then
  C_INFO='\033[1;36m'; C_OK='\033[1;32m'; C_WARN='\033[1;33m'; C_ERR='\033[1;31m'; C_OFF='\033[0m'
else
  C_INFO=''; C_OK=''; C_WARN=''; C_ERR=''; C_OFF=''
fi
info()  { echo -e "${C_INFO}==>${C_OFF} $*"; }
ok()    { echo -e "${C_OK}  ok${C_OFF} $*"; }
warn()  { echo -e "${C_WARN}  ! ${C_OFF} $*"; }
err()   { echo -e "${C_ERR}ERROR${C_OFF} $*" >&2; }

usage() {
  sed -n '3,28p' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//'
  exit 0
}

# ----------------------------------------------------------------------------
# Parse flags
# ----------------------------------------------------------------------------
for arg in "$@"; do
  case "$arg" in
    --no-docker)    RUN_DOCKER=0 ;;
    --keep-data)    WIPE_VOLUMES=0 ;;
    --no-backend)   RUN_BACKEND=0 ;;
    --no-inventory) RUN_INVENTORY=0 ;;
    --no-frontend)  RUN_FRONTEND=0 ;;
    --no-mobile)    RUN_MOBILE=0 ;;
    --background)   BACKGROUND=1 ;;
    -h|--help)      usage ;;
    *) err "Unknown option: $arg (try --help)"; exit 2 ;;
  esac
done

# ----------------------------------------------------------------------------
# Sanity checks / toolchain
# ----------------------------------------------------------------------------
mkdir -p "$LAUNCHER_DIR"

if (( ! BACKGROUND )); then
  if [[ -z "${DISPLAY:-}${WAYLAND_DISPLAY:-}" ]] || ! command -v "$TERMINAL_CMD" >/dev/null 2>&1; then
    warn "No graphical terminal ($TERMINAL_CMD) or display available; falling back to --background."
    BACKGROUND=1
  fi
fi

if ! command -v node >/dev/null 2>&1 && [[ -x "$NODE_HOME/bin/node" ]]; then
  export PATH="$NODE_HOME/bin:$PATH"
fi
if (( RUN_FRONTEND || RUN_MOBILE )) && ! command -v npm >/dev/null 2>&1; then
  err "npm not found. Install Node 20+ or set NODE_HOME (default: $NODE_HOME)."
  exit 1
fi

if [[ -z "${ANDROID_HOME:-}" && -d "$ANDROID_SDK_DIR" ]]; then
  export ANDROID_HOME="$ANDROID_SDK_DIR"
  export ANDROID_SDK_ROOT="$ANDROID_SDK_DIR"
  export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"
fi

info "Configuring JDK 25 (./scripts/ensure-java25.sh)..."
# shellcheck disable=SC1091
if source "$ROOT/scripts/ensure-java25.sh"; then
  set +e
  ok "Java 25 configured (JAVA_HOME=$JAVA_HOME)."
else
  set +e
  err "JDK 25 not found. Aborting."
  exit 1
fi

# Environment shared by every module window / background process.
ENV_PREAMBLE="export PATH=\"$PATH\"
export JAVA_HOME=\"$JAVA_HOME\"
export ANDROID_HOME=\"${ANDROID_HOME:-}\"
export ANDROID_SDK_ROOT=\"${ANDROID_SDK_ROOT:-}\""

# ----------------------------------------------------------------------------
# launch_module <title> <log-name> <script-body>
#   Writes <script-body> to a launcher .sh file, then either opens it in a new
#   terminal window (which stays open afterwards) or runs it in the background
#   with output in .dev-logs/<log-name>.log and a pid in .dev-logs/<log-name>.pid.
# ----------------------------------------------------------------------------
launch_module() {
  local title="$1"; local name="$2"; local body="$3"
  local sh_file="$LAUNCHER_DIR/${name}.sh"

  cat > "$sh_file" <<EOF
#!/usr/bin/env bash
# Auto-generated by run-all-wfm.sh — module: $title
$ENV_PREAMBLE
cd "$ROOT" || { echo "cannot cd to repo root"; exit 1; }
printf '\033]0;WFM :: %s\007' "$title"
echo "============================================================"
echo "  WFM module: $title"
echo "  repo: $ROOT"
echo "============================================================"
echo
$body
EOF
  chmod +x "$sh_file"

  if (( BACKGROUND )); then
    local log="$LOG_DIR/${name}.log"
    info "Starting in background: ${C_OK}$title${C_OFF} (log: .dev-logs/${name}.log)"
    CI=1 setsid bash "$sh_file" >"$log" 2>&1 < /dev/null &
    echo $! > "$LOG_DIR/${name}.pid"
  else
    local win_file="$LAUNCHER_DIR/${name}-window.sh"
    cat > "$win_file" <<EOF
#!/usr/bin/env bash
bash "$sh_file"
status=\$?
echo
echo "------------------------------------------------------------"
echo "[$title] process exited with code \$status."
echo "This window stays open. Close it or run bash commands."
echo "------------------------------------------------------------"
exec bash
EOF
    chmod +x "$win_file"
    info "Launching window: ${C_OK}$title${C_OFF}"
    "$TERMINAL_CMD" --title="WFM :: $title" -- bash "$win_file" >/dev/null 2>&1 &
  fi
  # small stagger so windows/ports come up in a sensible order
  sleep 2
}

# ----------------------------------------------------------------------------
# Step 1: Docker engine + PostgreSQL
# ----------------------------------------------------------------------------
start_docker() {
  if docker info >/dev/null 2>&1; then
    ok "Docker is already running."
    return 0
  fi

  info "Starting Docker engine (systemctl start docker)..."
  if ! systemctl start docker 2>/dev/null && ! sudo systemctl start docker; then
    err "Could not start the docker service. Start it manually: sudo systemctl start docker"
    return 1
  fi

  info "Waiting for Docker engine (up to ${DOCKER_WAIT_SECONDS}s)..."
  local waited=0
  while ! docker info >/dev/null 2>&1; do
    sleep 3; waited=$((waited + 3))
    if (( waited >= DOCKER_WAIT_SECONDS )); then
      err "Docker did not become ready within ${DOCKER_WAIT_SECONDS}s."
      err "If it says 'permission denied', add yourself to the docker group: sudo usermod -aG docker \$USER"
      return 1
    fi
    printf '.'
  done
  echo
  ok "Docker engine is ready."
}

if (( RUN_DOCKER )); then
  start_docker || { err "Cannot continue without Docker. Aborting."; exit 1; }

  if (( WIPE_VOLUMES )); then
    info "Cleaning up: stopping containers and removing Docker volumes..."
    ( cd "$ROOT" && docker compose down --volumes --remove-orphans ) \
      && ok "Containers stopped and volumes removed." \
      || warn "docker compose down reported an issue (continuing anyway)."
  else
    warn "--keep-data: keeping existing Docker volumes."
  fi

  info "Starting PostgreSQL (backend :5432 + inventory :5433)..."
  if bash "$ROOT/scripts/dev-up-postgres.sh"; then
    ok "PostgreSQL is up."
  else
    err "Failed to start PostgreSQL. Aborting."
    exit 1
  fi

  info "Seeding the database (./scripts/seed-postgres.sh)..."
  if bash "$ROOT/scripts/seed-postgres.sh"; then
    ok "Database seeded."
  else
    err "Database seeding failed. Aborting."
    exit 1
  fi
else
  warn "--no-docker: assuming Docker + PostgreSQL are already running and seeded."
fi

# ----------------------------------------------------------------------------
# Step 2: Launch each module
# ----------------------------------------------------------------------------

# --- Backend (http://localhost:8080) ---
if (( RUN_BACKEND )); then
  launch_module "Backend (8080)" "wfmbackend" '
echo "==> Java version:"
java --version
echo
echo "==> Starting backend on http://localhost:8080/swagger-ui/index.html"
exec ./scripts/dev-run-backend.sh
'
fi

# --- Inventory stub (http://localhost:7001) ---
if (( RUN_INVENTORY )); then
  launch_module "Inventory (7001)" "wfminventory" '
cd "'"$ROOT"'/WFMInventoryStub" || exit 1
echo "==> Starting Inventory stub on http://localhost:7001/swagger-ui/index.html"
exec bash ./gradlew bootRun
'
fi

# --- Frontend (WFMApp): build + start (http://localhost:3000) ---
if (( RUN_FRONTEND )); then
  launch_module "Frontend (3000)" "wfmapp" '
cd "'"$ROOT"'/WFMApp" || exit 1
[[ -f .env.local ]] || { [[ -f .env.local.example ]] && cp .env.local.example .env.local; }
[[ -d node_modules ]] || { echo "==> npm install"; npm install || exit 1; }
echo "==> Building UI (npm run build)..."
npm run build || exit 1
echo
echo "==> Starting UI on http://localhost:3000/login (npm run start)..."
exec npm run start
'
fi

# --- Mobile (WFMMobile): expo start --clear ---
if (( RUN_MOBILE )); then
  launch_module "Mobile (Expo)" "wfmmobile" '
cd "'"$ROOT"'/WFMMobile" || exit 1
[[ -f .env.local ]] || { [[ -f .env.example ]] && cp .env.example .env.local; }
[[ -d node_modules ]] || { echo "==> npm install"; npm install || exit 1; }
echo "==> Starting Expo. Press \"a\" to launch the Android app."
echo "    (Alternative: run \"npm run android\" in this window.)"
exec npx expo start --clear
'
fi

# ----------------------------------------------------------------------------
# Summary
# ----------------------------------------------------------------------------
echo
if (( BACKGROUND )); then
  info "All requested modules started in the background."
  echo "  Logs: tail -f .dev-logs/{wfmbackend,wfminventory,wfmapp,wfmmobile}.log"
else
  info "All requested modules launched in separate terminal windows."
fi
echo
echo "  Backend    -> http://localhost:8080/swagger-ui/index.html"
echo "  Inventory  -> http://localhost:7001/swagger-ui/index.html"
echo "  Frontend   -> http://localhost:3000/login"
echo "  Mobile     -> Expo (window: press 'a' for Android; background: see wfmmobile.log)"
echo
echo "  Stop background modules + DB later with: ./scripts/dev-down.sh"
ok "Done."
