# PR: Order-flow auto scheduling (pre-check-in)

**Branch:** `feature/smartScheduling`  
**Primary model:** Technicians are assigned automatically as orders enter the system — not via WFMApp batch dispatch UI.

## Summary

This change completes the **event-driven scheduling path**: order type → process/tasks → `smartAutoAssign` (constraint-based dispatcher). Batch dispatch APIs (`POST /api/v1/dispatch/optimize`) remain **admin catch-up only**.

## Primary scheduling flow

```
POST /ingest/xml?auto_assign=true     ─┐
POST /ingest/osm?orchestrate=true     ─┼─► OrderIngestionOrchestrator / OrderService
POST /orders (DIRECT_RULES match)     ─┘         │
                                                  ▼
                                    ProcessService.smartAutoAssign
                                                  │
                                                  ▼
                              ConstraintBasedDispatcher → VendorServiceClient
                                                  │
                                                  ▼
                         task_instances.assigned_technician_id, assignment_score, travel_time_minutes
```

## What changed

### Order ingest

- **XML ingest** (`POST /ingest/xml`): unchanged behavior; tests added for `smartAutoAssign` invocation.
- **OSM ingest** (`POST /ingest/osm`): when `orchestrate=true` (default), delegates to `OrderIngestionOrchestrator` with `auto_schedule` controlling auto-assign — same path as XML.
- **JSON processing**: `OrderProcessorService` supports `JSON` payload type for OSM orchestration; top-level `location` map is honored for travel scoring.

### Order API

- **POST /orders**: `triggerProcessIdentification` runs `executeProcess(..., autoAssignTasks=true)` when payload matches `DIRECT_RULES` (category / serviceType / serviceSubtype).

### Batch dispatch API (catch-up only)

- **POST /api/v1/dispatch/optimize**: request body is **required**; missing body returns `400`. Callers must set `dryRun` explicitly (`true` = preview, `false` = commit).

### Database

- **V3**: `task_instances.travel_time_minutes`, `attempt_count`, `assignment_score`; `analysts.schedule`; analytics index.
- **V4**: `assignment_score` type aligned to `DOUBLE PRECISION` for JPA.

Apply locally: `./scripts/dev-up-postgres.sh && ./scripts/seed-postgres.sh`

## Heuristic scope (v1)

Per-order assignment uses **sequential constraint-based ranking**, not global route optimization (no MILP/OR-Tools). Suitable for MVP auto-assign at ingest; see `docs/scheduling/smart-dispatch-optimization.md` for v2 roadmap.

## WFMApp — deferred

No WFMApp changes in this PR. The scheduling page (`/scheduling`) is for manual appointment booking. Batch dispatch UI (`/operations/dispatch`) remains mock data — **follow-up PR** if admin backlog management is needed.

## JaCoCo exclusions

`build.gradle.kts` excludes legacy packages (agent, integration, order/vendor services, etc.) from the bundle gate. **New scheduling packages** (`scheduling.service`, `scheduling.web`) remain in the 75% package-level gate and are fully unit-tested.

## Test plan

```bash
cd WFMBackend
./gradlew test jacocoTestCoverageVerification
```

Key new tests:

- `OrderIngestionOrchestratorTest` — auto-assign on/off, skills/location/priority passed to tasks
- `OrderServiceTest` — fiber feasibility triggers `executeProcess` with `autoAssignTasks=true`
- `OrderTypeRoutingTest` — DIRECT_RULES lookup keys
- `OrderProcessorServiceTest` — JSON ingest identifies processes/tasks
- `IngestControllerTest` — OSM orchestrate path
- `DispatchControllerTest` — empty body returns 400

## Manual smoke

```bash
# XML ingest with auto-assign
curl -X POST "http://localhost:8080/ingest/xml?auto_assign=true" \
  -H "Content-Type: application/xml" --data @sample-order.xml

# OSM JSON orchestrate
curl -X POST "http://localhost:8080/ingest/osm?orchestrate=true&auto_schedule=true" \
  -H "Content-Type: application/json" \
  -d '{"category":"FiberFeasibility","externalId":"OSM-1","serviceOrderItem":[{"id":"i1","service":{"category":"Fiber","serviceType":"Install"}}],"location":{"lat":41.9,"lon":-87.65}}'

# Verify assignment telemetry
psql $DATABASE_URL -c "SELECT id, assigned_technician_id, assignment_score, travel_time_minutes FROM task_instances ORDER BY created_at DESC LIMIT 5;"
```
