# Order-flow auto scheduling — pre-check-in notes

**Branch:** `feature/smartScheduling`  
**Primary model:** Technicians are assigned automatically as orders enter the system. Order type drives process/task creation; `smartAutoAssign` runs constraint-based ranking at task creation time.

---

## Primary scheduling path (order ingest)

```text
Order entry (XML / JSON / POST /orders)
  → Order type rules (DIRECT_RULES + extraction_rules.json)
  → Process + tasks (skills, priority, location, duration)
  → ProcessService.smartAutoAssign (ConstraintBasedDispatcher)
  → Vendor assign + travel_time_minutes + assignment_score persisted
```

**Entry points:**

| Endpoint | Auto-assign trigger |
|----------|---------------------|
| `POST /ingest/xml?auto_assign=true` (default) | `OrderIngestionOrchestrator` → `smartAutoAssign` per task |
| `POST /ingest/osm?orchestrate=true&auto_schedule=true` (defaults) | Same orchestrator via JSON payload type |
| `POST /orders` | `triggerProcessIdentification` → `executeProcess(autoAssignTasks=true)` |

---

## Secondary path (admin catch-up only)

| Endpoint | Purpose |
|----------|---------|
| `POST /api/v1/dispatch/optimize` | Batch assign **unassigned backlog**; body required with explicit `dryRun` |
| `GET /api/v1/dispatch/tasks/pending` | Preview backlog + top candidate |
| `GET /api/v1/analytics/scheduling` | KPIs |

This is **heuristic sequential dispatch** (priority order + in-memory calendar), not global route optimization. See [smart-dispatch-optimization.md](./smart-dispatch-optimization.md).

---

## WFMApp — deferred

WFMApp is **not required** for order-flow scheduling:

- [`WFMApp/app/scheduling/page.tsx`](../WFMApp/app/scheduling/page.tsx) — manual appointment booking + AI suggestions
- [`WFMApp/app/operations/dispatch/page.tsx`](../WFMApp/app/operations/dispatch/page.tsx) — mock data; not wired to dispatch APIs

**Follow-up PR:** Wire dispatch board to batch APIs if admin backlog UI is needed.

---

## Database migrations (required)

Apply before running auto-assign in dev/CI:

- `V3__dispatch_optimization.sql` — `travel_time_minutes`, `assignment_score`, `attempt_count`, analytics index
- `V5__fix_assignment_score_type.sql` — `assignment_score` as `DOUBLE PRECISION`

```bash
./scripts/dev-up-postgres.sh
./scripts/seed-postgres.sh
```

Verify: assigned tasks have non-null `assignment_score` and `travel_time_minutes`.

---

## JaCoCo exclusions (PR review note)

[`WFMBackend/build.gradle.kts`](../WFMBackend/build.gradle.kts) excludes legacy packages (agent, integration, order/vendor services, etc.) from the bundle gate. **New scheduling code** (`com.wfm.integrated.scheduling.service`, `.web`) remains in the 75% per-package gate and is fully unit-tested.

---

## Test commands

```bash
cd WFMBackend
./gradlew test --tests "com.wfm.integrated.integration.*"
./gradlew test --tests "com.wfm.integrated.order.service.OrderServiceTest"
./gradlew test --tests "com.wfm.integrated.process.service.ProcessServiceTest"
./gradlew test --tests "com.wfm.integrated.scheduling.*"
./gradlew test jacocoTestCoverageVerification
```
