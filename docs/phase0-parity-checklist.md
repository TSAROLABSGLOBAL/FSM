# Phase 0 — Parity checklist

Sign-off target: behavioral match with **wfmUnified**, implemented in wfmIntegrated on PostgreSQL.

Last validated: 2026-05-16 (Python `wfmServices` + `intServices` vs `WFMBackend` monolith + `WFMApp` / `WFMMobile`).

## Authentication

- [x] POST `/auth/login` — admin `admin` / `Admin@2026!`
- [x] POST `/auth/login` — demo manager/tech users
- [x] POST `/auth/login` — seeded technician (Postgres `technicians` + `SEEDED_TECHNICIAN_PASSWORD`)
- [x] POST `/auth/verify` — HS256 JWT from config-service secret
- [ ] POST `/auth/verify` — Azure AD RS256 (when `AZURE_CLIENT_ID` set)
- [ ] POST `/auth/refresh` — WFMApp calls `/auth/refresh`; not implemented in Java

## Orders

- [x] GET `/orders` — list with status, search, skip, limit
- [x] GET `/orders/{id}` — by 24-char hex id or `external_id`
- [x] POST `/orders` — create + process routing (`OrderService.triggerProcessIdentification`)
- [x] GET `/orders/{id}/details` — process instances + embedded tasks
- [x] POST `/orders/{id}/refresh-progress`
- [x] PUT `/orders/{id}`
- [ ] DELETE `/orders/{id}`

## Process & tasks

- [x] Process instance CRUD + list by order (`ProcessController`)
- [x] Task instance CRUD + complete + sequencing checks (`ProcessService`)
- [x] BPMN start/complete via `BpmnEngineClient` (Spiff HTTP or embedded stub)
- [x] `smartAutoAssign` on task create (in-process vendor client; constraint-based dispatcher on `feature/smartScheduling`)
- [x] Auto-assign telemetry on `task_instances` — requires Flyway `V3` + `V4` (`travel_time_minutes`, `assignment_score`)
- [x] Order-flow auto-assign: `POST /ingest/xml`, `POST /ingest/osm?orchestrate=true`, `POST /orders` (DIRECT_RULES)
- [x] Task notes API `/api/v1/tasks/{id}/notes` (Java; Python `task_service` is health-only)

## Vendor

- [x] GET `/technicians/available` — skill/geo filter
- [x] POST `/tasks/{id}/assign`, DELETE `/tasks/{id}/unassign`
- [x] Vendors CRUD `/vendors/**`
- [x] Technicians CRUD `/technicians/**`
- [x] Leads CRUD `/leads/**`, `/technicians/{id}/lead`

## Scheduler (analyst jobs)

- [x] Jobs & analysts CRUD
- [x] POST `/jobs/{id}/schedule` — `SchedulerEngine` (round_robin, least_loaded, skill_based, priority_based)
- [x] GET `/reports/orders/{orderId}/jobs-summary`
- [ ] `/api/v1/assignments/**` — `assignment_router.py` + `TaskAssignmentEngine` not ported

## Scheduling (appointments)

- [x] POST/GET appointments, suggestions, assign, unassign, cancel
- [x] GET/PUT `/api/v1/config/scheduling`
- [x] GET `/api/v1/technicians` (scheduling view)
- [x] PATCH `/api/v1/appointments/{id}` — reschedule/reassign SCHEDULED appointments

## Notifications

- [x] POST `/api/v1/notifications/send` (JWT + `X-Internal-Notifications-Key`)
- [x] Push register/unregister, user inbox, mark-read
- [ ] Live Expo push to `exp.host` (mock only unless `EXPO_PUSH_MOCK=false` + HTTP client added)

## Integration (`intServices`)

- [x] POST `/ingest/xml`, POST `/ingest/osm` (simplified rules path)
- [x] GET ingest order status endpoints
- [ ] Full OSM orchestration parity with Python `ingest.py`
- [ ] Applications/endpoints admin API (`intServices/routers/applications.py`)

## Paperless

- [x] REST proxy `/api/paperless/rest/**` → `wfm.paperless.base-url`
- [x] WFMApp uses same-origin `/api/paperless/rest` (not backend proxy for Paperless host)

## Seed

- [x] Skip when orders exist (`SKIP_SEED_IF_POPULATED`)
- [x] `SEED_FORCE` flag recognized
- [x] Java operational seed (`OperationalSeedService` — multi-service orders 1–10: roofing, auto, plumbing, HVAC, electrical, vet, fiber; `process_rules`)
- [x] `./scripts/seed-postgres.sh` (local Docker PostgreSQL)
- [x] Export `docs/seeded-technician-credentials.csv`

## Clients

- [x] WFMApp copied; proxy defaults → `http://localhost:8080` (`WFMApp/.env.local.example`)
- [x] WFMMobile copied; `EXPO_PUBLIC_WFM_BACKEND_URL` monolith mode (`WFMMobile/.env.example`)
- [x] WFMApp vendor admin pages — vendor/technician/lead CRUD on monolith
- [ ] WFMApp Azure AD login without RS256 verify in Java
- [x] WFMMobile notification + process + order paths align with monolith URLs when `EXPO_PUBLIC_WFM_BACKEND_URL` set

## Tests mapped from wfmUnified

- [x] Inventory `tests/unit/` → `PythonTestMapping.java`
- [x] Auth, order, process, vendor, integration ingest, scheduler engine, scheduling scoring, notification unit tests (30 Java test classes)
- [ ] Run `./gradlew test` in CI/local (requires JDK 25 on agent)
- [x] JaCoCo coverage gate in `build.gradle.kts` (80% bundle / 75% domain packages)
