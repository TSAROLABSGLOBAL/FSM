# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## What this project is

**wfmIntegrated** is a field-service management (WFM) mono-repo: a Spring Boot 3.5 monolith (`WFMBackend`) exposes all REST APIs on port **8080**, backed by PostgreSQL with Flyway migrations. `WFMApp` (Next.js 15) is the admin/dispatch UI; `WFMMobile` (Expo SDK 54) serves technicians in the field.

## Prerequisites

- **Java 25** (Temurin / `brew install openjdk@25`)
- **Gradle 9.5** — use the wrapper `./gradlew` inside `WFMBackend/`
- **Node 20+**
- **Docker Desktop** — for local PostgreSQL

## Commands

### Local dev startup (from repo root)

```bash
cp .env.sample .env                # once
./scripts/dev-up-postgres.sh       # start Docker Postgres on :5432
./scripts/seed-postgres.sh         # apply Flyway schema + seed sample data
./scripts/dev-run-backend.sh       # start WFMBackend on :8080 (foreground)
```

One-liner (Postgres + backend in background):
```bash
./scripts/dev-up.sh
```

Full stack (adds WFMApp + Expo):
```bash
./scripts/dev-up-all.sh
./scripts/dev-down.sh   # stop everything
```

### WFMBackend (Java)

```bash
cd WFMBackend
./gradlew bootRun                                          # run locally
./gradlew bootRun --args='--spring.profiles.active=dev'   # verbose DEBUG logs
./gradlew test                                            # run all tests
./gradlew test jacocoTestCoverageVerification             # tests + coverage gate (CI)
./gradlew test --tests "com.wfm.integrated.order.*"       # run single test class/package
./gradlew bootJar                                         # build fat JAR
```

Coverage report: `WFMBackend/build/reports/jacoco/test/html/index.html`

Backend log (when started via dev-up): `tail -f .dev-logs/wfmbackend.log`

Debug individual requests with correlation ID:
```bash
curl -H "X-Correlation-Id: my-debug-1" http://localhost:8080/orders
```

### WFMApp (Next.js)

```bash
cd WFMApp
npm install
npm run dev          # admin UI on :3000
npm run dev:admin    # also :3001 (alternate port)
npm run dev:bpmn     # BPMN designer only on :3100
npm run lint
```

### WFMMobile (Expo)

```bash
cd WFMMobile
npm install
npm start                # expo dev server (Metro)
npm run android          # build + install dev build on Android emulator
npm run android:go       # Expo Go mode (no push notifications)
npm run android:device   # physical Android device (requires .env.local with LAN IP)
npm run ios              # iOS simulator
npx tsc --noEmit        # TypeScript check
```

For push notifications: use `npm run android` (not Expo Go), and a Google Play–enabled emulator image.

## Architecture

### System topology

```
WFMApp (Next.js :3000) ──┐
WFMMobile (Expo)         ├──► WFMBackend (Spring Boot :8080) ──► PostgreSQL :5432
External ingest          ┘         │
                                   ├──► Spiff BPMN engine :8100   (optional)
                                   ├──► Paperless-ngx :8020        (optional)
                                   └──► Expo Push API              (optional)
```

The external Spiff BPMN and Paperless-ngx services live in the sibling `wfmUnified` repo.

### WFMBackend package layout

All domains share one deployable JAR and one PostgreSQL schema. Package names are legacy microservice names — they are all in-process:

| Package | Domain |
|---------|--------|
| `order` | Work orders, process identification |
| `process` | Process/task instances, BPMN execution |
| `vendor` | Vendors, technicians, leads, assignment |
| `task` | Task notes, document uploads |
| `scheduling` | Appointment booking, scheduling config |
| `scheduler` | Analyst jobs and reporting |
| `notification` | In-app alerts + Expo push tokens |
| `integration` | XML/OSM order ingest (`/ingest/*`) |
| `paperless` | Proxy to Paperless-ngx |
| `agent` | AI scheduling agent (Phase 1–2; Spring AI + OpenAI) |
| `security` | JWT filter, `SecurityConfig` |
| `common` | Logging, `GlobalExceptionHandler`, health |
| `seed` | Flyway + sample data seeder |
| `config` | Auth (`/auth/login`, `/auth/verify`) |

Entry point: `WfmIntegratedApplication.java` (`@SpringBootApplication`).

Schema is defined in a single Flyway migration: `WFMBackend/src/main/resources/db/migration/V1__initial_schema.sql`. New migrations must be added as `V2__...`, `V3__...` etc.

### Key data flows

**Order creation:** `POST /orders` → `OrderService.createOrder` → saves `OrderDocument` → calls `triggerProcessIdentification` → `ProcessService` creates `process_instances` / `task_instances` → optionally calls `BpmnEngineClient`.

**BPMN modes:** controlled by `BPMN_ENGINE_TYPE` env var:
- `spiff` (default): HTTP to `BPMN_ENGINE_URL` via `SpiffBpmnEngineClient`; falls back to predefined template tasks on failure
- `embedded`: `EmbeddedBpmnEngineClient` is a no-op; always uses template fallback

**Order dual representation:** `orders` table stores both normalized rows in `process_instances`/`task_instances` AND denormalized JSONB columns (`processes`, `process_instances`, `identified_processes`) for API compatibility. Both must stay in sync.

**Auth:** Stateless JWT (`SecurityConfig` — `STATELESS` session). `AuthController` issues tokens; `JwtAuthenticationFilter` validates on all protected routes. Users are hardcoded in `AuthService` (no users table). Many GET endpoints are `permitAll` — including `/orders`, `/task-instances`, `/process-instances`.

**Auto-assign:** `ProcessService.executeProcess` → `VendorServiceClient.findAvailableTechnicians` + assign (in-process, not HTTP). Max distance: `AUTO_ASSIGN_MAX_DISTANCE_KM` (default 12 km).

### WFMApp BFF proxy

When `NEXT_PUBLIC_USE_BACKEND_PROXY=true`, the browser calls Next.js routes under `/api/backend/[service]/[...path]`, which forward to WFMBackend. All service names (`order`, `process`, `vendor`, `auth`, etc.) resolve to the same monolith at `:8080`. This mapping is in `WFMApp/app/api/backend/[service]/route.ts`.

WFMApp has two deploy modes, switched via env vars and `npm run dev:bpmn`:
- **Admin mode** (`NEXT_PUBLIC_BPMN_DESIGNER_ONLY=false`): full dispatch/scheduling UI
- **BPMN designer mode** (`NEXT_PUBLIC_BPMN_DESIGNER_ONLY=true`): only the BPMN modelling interface, redirects all other routes

### WFMMobile URL resolution

`WFMMobile/src/data/api/apiClient.ts` resolves URLs in priority order:
1. Explicit `EXPO_PUBLIC_*_URL` env var (e.g. `EXPO_PUBLIC_AUTH_URL`)
2. `EXPO_PUBLIC_API_HOST` + hardcoded port (legacy per-service ports 8002–8013, but all map to :8080 on the monolith)
3. Default `10.0.2.2:{port}` (Android emulator host alias)

For physical devices, set `EXPO_PUBLIC_WFM_BACKEND_URL=http://<LAN-IP>:8080` in `WFMMobile/.env.local`.

### AI agent (Phase 1–2)

Controlled by `WFM_AI_ENABLED` and `WFM_AI_MODE` (`OFF` | `SHADOW` | `RECOMMEND`). Requires `OPENAI_API_KEY` — the backend **fails to start** if `WFM_AI_ENABLED=true` without a key. Keep `WFM_AI_ENABLED=false` locally unless developing the agent. The `agent` package uses Spring AI and lives under `com.wfm.integrated.agent`.

## Error handling conventions (WFMBackend)

Use typed exceptions; `GlobalExceptionHandler` maps them to RFC 7807 Problem Details:
- `ResourceNotFoundException` → 404
- `BusinessRuleViolationException` → 409
- `DownstreamServiceException` → 502 (for BPMN/Paperless failures)

Do not catch exceptions in controllers unless a legacy client requires a specific response body.

## CI

Azure Pipelines (root `azure-pipelines.yml`) runs on `main` / `develop`:
1. `./gradlew test jacocoTestCoverageVerification` (coverage gate)
2. `./gradlew bootJar`

The JaCoCo coverage gate must pass. WFMApp has a separate `WFMApp/azure-pipelines.yml` (not wired into the root pipeline).

## Known issues / gotchas

- `VENDOR_SERVICE_URL` and `ORDER_SERVICE_URL` in `application.yml` look like microservice URLs but always point to the same monolith — they are legacy config kept for parity.
- The WFMMobile README and some stale comments still reference the old per-service ports (8002–8013). The monolith is `:8080` for everything.
- OSM order ingest (`/ingest/osm`) is partially implemented — see `docs/phase0-parity-checklist.md`.
- Seeded tech credentials export to `docs/seeded-technician-credentials.csv` after `seed-postgres.sh`.
