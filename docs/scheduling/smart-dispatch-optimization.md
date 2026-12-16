# Smart Scheduling & Dispatch Optimization — Implementation Review

**Document owner:** Engineering  
**Last reviewed:** 2026-06-17  
**Scope:** `WFMBackend` — `com.wfm.integrated.scheduling`, `ProcessService.smartAutoAssign`, related DB migrations and AI agent hooks  
**Status:** Implemented (v1.0 batch optimizer)

---

## Executive Summary

WFMBackend now includes a **constraint-based dispatch engine** that replaces the previous greedy “closest technician first” auto-assign logic. The system ranks technicians using hard feasibility checks (skills, capacity, radius, calendar) and a weighted heuristic score (skill, travel, workload, SLA priority). A **batch optimizer** assigns multiple pending tasks in priority order while preventing within-batch double-booking via in-memory calendar state.

This is **heuristic sequential dispatch**, not a global mathematical optimizer (no MILP, no backtracking, no route re-optimization). It is suitable for MVP dispatch assistance and automated assignment at order creation, with room to evolve toward richer optimization.

---

## Business Capabilities Delivered

| Capability | Description | Entry point |
|------------|-------------|-------------|
| **Smart auto-assign** | Assigns a single task at process execution / ingest using constraint + score ranking | `ProcessService.smartAutoAssign()` |
| **Batch dispatch** | Assigns many unassigned tasks in priority + SLA order; supports dry-run preview | `POST /api/v1/dispatch/optimize` |
| **Pending task preview** | Shows each unassigned task with its top passing candidate | `GET /api/v1/dispatch/tasks/pending` |
| **Technician availability** | Day view of utilization and calendar blocks | `GET /api/v1/dispatch/technicians/availability` |
| **Scheduling KPIs** | SLA compliance, utilization, MTTR, assignment rate, pending by priority | `GET /api/v1/analytics/scheduling` |
| **AI recommendations** (optional) | LLM-ranked alternatives when `WFM_AI_MODE=RECOMMEND` | `POST /api/v1/ai/recommendations/dispatch/tasks/{taskId}` |
| **Assignment telemetry** | Persists travel ETA and assignment score on each task | `task_instances.travel_time_minutes`, `assignment_score` |

---

## Architecture Overview

```mermaid
flowchart TB
    subgraph Triggers
        A[Order / Process execution]
        B[Order ingest autoAssign]
        C[Dispatch API batch optimize]
        D[Manual process trigger]
    end

    subgraph Core
        PS[ProcessService.smartAutoAssign]
        BDS[BatchDispatchService]
        CBD[ConstraintBasedDispatcher]
        SS[SchedulingScoring]
        ESS[EnhancedSchedulingScorer]
    end

    subgraph Data
        TI[(task_instances)]
        TECH[(technicians)]
        CFG[(scheduling_config)]
    end

    subgraph External
        VSC[VendorServiceClient.assignTask]
        NOTIF[NotificationService]
        AI[AgentOrchestrationService]
    end

    A --> PS
    B --> PS
    D --> PS
    C --> BDS
    PS --> CBD
    BDS --> CBD
    CBD --> SS
    CBD --> ESS
    CBD --> TECH
    CBD --> TI
    CBD --> CFG
    PS --> VSC
    BDS --> VSC
    PS --> NOTIF
    PS --> AI
    BDS --> TI
```

### Package layout

```
com.wfm.integrated.scheduling
├── service/
│   ├── ConstraintBasedDispatcher.java   # Hard constraints + candidate ranking
│   ├── BatchDispatchService.java        # Multi-task sequential optimizer
│   ├── SchedulingAnalyticsService.java  # KPI computation
│   ├── SchedulingScoring.java           # Haversine, skill/travel/workload math
│   ├── DispatchRequest.java             # Input DTO (record)
│   └── DispatchCandidate.java           # Output DTO (record)
└── web/
    ├── DispatchController.java          # /dispatch/* APIs
    └── SchedulingController.java        # /analytics/scheduling (+ appointments)

com.wfm.integrated.process.service.ProcessService
└── smartAutoAssign()                    # Single-task auto-assign integration
```

---

## Dispatch Algorithm (v1.0)

### Phase 1 — Hard constraints (reject or pass)

For each active technician in the skill-filtered pool:

| Constraint | Rejection reason | Notes |
|------------|------------------|-------|
| Status not `active` | `inactive` | |
| `currentTaskCount >= maxConcurrentTasks` | `at_capacity` | |
| Required skills not 100% matched | `skills_incomplete` | Partial match scores 50% in soft scoring but fails hard gate |
| Unknown tech location when task has coordinates | `location_unknown` | |
| Haversine distance > `radiusKm` | `out_of_radius` | 12 km default for auto-assign; 50 km for batch |
| Calendar overlap in scheduling window | `calendar_conflict` | 15-minute travel buffer each side |

Calendar merges live technician calendar (`technicianRepository.calendarFor`) with **in-memory synthetic blocks** during batch runs to prevent assigning the same tech twice before DB writes.

### Phase 2 — Soft scoring (passing candidates only)

Default weights from `scheduling_config` (fallback: skill 50%, travel 30%, workload 20%):

```
finalScore = skillVal * w_skill + travelVal * w_travel + workloadVal * w_workload
```

`EnhancedSchedulingScorer` blends SLA priority (10% weight):

| Priority | SLA factor |
|----------|------------|
| critical / emergency | 100 |
| high | 85 |
| medium | 70 |
| low | 55 |

Travel score uses haversine distance and configurable `avg_speed_kmh` (default 40 km/h). Workload score is inverse utilization (`currentTaskCount / maxConcurrentTasks`).

**Travel chaining:** If the technician has a prior task the same day ending before the window, chained travel minutes from the prior task location are computed and included in the rationale — but **not** currently factored into ranking score or hard calendar checks.

### Phase 3 — Selection

- **Auto-assign:** Best passing candidate; optional **preferred-technician boost** promotes a sibling task’s assigned tech on the same order when they still pass constraints.
- **Batch:** Tasks sorted by priority tier (critical → low), then `scheduledEnd` ascending. Each task gets the top passing candidate; in-memory booking updated for subsequent tasks.

---

## REST API Reference

All endpoints under `/api/v1` require **JWT authentication** (not in `permitAll` list).

### `POST /dispatch/optimize`

Batch-assign pending tasks.

**Request body (optional):**
```json
{
  "taskIds": ["task-1", "task-2"],
  "dryRun": true
}
```

- Omit `taskIds` or pass empty list → all unassigned tasks for tenant (`status IN pending, ready, created, unassigned`).
- Default `dryRun=true` when body is omitted.

**Response:**
```json
{
  "planId": "uuid",
  "assignments": [
    {
      "taskId": "...",
      "taskName": "...",
      "technicianId": "...",
      "technicianName": "...",
      "score": 87.5,
      "travelEtaMinutes": 12,
      "rationale": "Tech A: skill match 100%, ...",
      "dryRun": false
    }
  ],
  "unassignableTaskIds": ["..."],
  "optimizerVersion": "v1.0",
  "totalScoredCandidates": 42
}
```

### `GET /dispatch/tasks/pending`

Returns unassigned tasks with `topCandidate` (best passing `DispatchCandidate` or `null`).

### `GET /dispatch/technicians/availability?date=2026-06-15`

Returns active technicians with utilization % and calendar entries for the given UTC day.

### `GET /analytics/scheduling?from=...&to=...`

Returns KPIs for the tenant (default window: last 30 days):

| KPI | Definition |
|-----|------------|
| `slaCompliancePct` | % of completed tasks with `actualEnd <= scheduledEnd` in window |
| `technicianUtilizationPct` | Avg `currentTaskCount / maxConcurrentTasks` across active techs |
| `mttrHours` | Mean actual task duration for completed tasks in window |
| `assignmentSuccessRate` | % of all tenant tasks with `assignedTechnicianId` set |
| `pendingTasksByPriority` | Count map of unassigned tasks by priority |

---

## Integration Points

### Process lifecycle

`ProcessService.executeProcess()` calls `smartAutoAssign()` for each created task when `auto_assign_tasks=true` on the execute request. Same path used by order ingest when `autoAssign` flag is set.

On successful auto-assign:
- Task status → `assigned`
- `travel_time_minutes` and `assignment_score` persisted
- Push notification via `NotificationService.notifyTaskAssigned`
- Optional shadow AI comparison via `AgentOrchestrationService.runShadowComparisonForTask`

### Batch dispatch

- Uses `VendorServiceClient.assignTask()` (same as auto-assign)
- Logs decision to `AiDecisionLogService` with action `BATCH_ASSIGNED`
- Does **not** send technician notifications (gap vs auto-assign)

### AI agent (Phase 1–2)

Separate path via `SchedulingCandidateService.loadTaskContext()` → `SchedulingIntelligenceAgent.recommendForTask()`. Requires `WFM_AI_MODE=RECOMMEND` and `OPENAI_API_KEY`. Does not use `ConstraintBasedDispatcher` directly; applies lighter calendar filtering in candidate building.

---

## Database Changes

### `V3__dispatch_optimization.sql`

```sql
ALTER TABLE task_instances
    ADD COLUMN travel_time_minutes INT,
    ADD COLUMN attempt_count INT NOT NULL DEFAULT 1,
    ADD COLUMN assignment_score DOUBLE PRECISION;  -- type fixed in V4

ALTER TABLE analysts ADD COLUMN schedule JSONB NOT NULL DEFAULT '[]';

CREATE INDEX idx_task_instances_analytics ON task_instances (status, tenant_id, scheduled_end);
```

### Entity: `TaskInstanceDocument`

New fields: `travelTimeMinutes`, `attemptCount` (default 1), `assignmentScore`.

> **Note:** `attempt_count` is defined in schema but not incremented by dispatch code yet.

---

## Configuration

| Setting | Source | Default |
|---------|--------|---------|
| Auto-assign max radius | `AUTO_ASSIGN_MAX_DISTANCE_KM` / `application.yml` | 12 km |
| Batch optimize radius | Hardcoded in `BatchDispatchService` | 50 km |
| Scoring weights | `GET/PUT /api/v1/config/scheduling` | skill 0.5, travel 0.3, workload 0.2 |
| Avg travel speed | `scheduling_config.avg_speed_kmh` | 40 km/h |
| Travel buffer | `ConstraintBasedDispatcher.TRAVEL_BUFFER_MINUTES` | 15 min |

---

## Test Coverage

| Test class | Coverage focus |
|------------|----------------|
| `ConstraintBasedDispatcherTest` | All hard constraints, ranking order, in-memory booking, travel chaining |
| `BatchDispatchServiceTest` | Dry-run, priority sort, unassignable tasks, in-memory conflict |
| `DispatchControllerTest` | REST contract for optimize / pending / availability |
| `SchedulingAnalyticsServiceTest` | KPI calculations |
| `ProcessServiceTest` | `smartAutoAssign` success, skip, no candidates, vendor failure |

Run: `cd WFMBackend && ./gradlew test --tests "com.wfm.integrated.scheduling.*"`

---

## Staff Engineer Review — Strengths

1. **Clear separation of concerns** — dispatcher, batch orchestration, analytics, and HTTP layer are well-factored.
2. **Explicit constraint model** — rejection reasons on `DispatchCandidate` aid debugging and UI surfacing.
3. **Batch double-booking guard** — in-memory calendar merge is a pragmatic v1 fix for sequential assignment.
4. **Configurable scoring** — weights and speed via existing `scheduling_config` table.
5. **Dry-run support** — enables dispatch UI “preview plan” without side effects.
6. **Telemetry** — assignment score and travel ETA persisted for analytics and audit.
7. **Order cohesion** — preferred-technician boost keeps multi-task orders on one tech when feasible.
8. **Solid unit tests** — core constraint paths and batch behavior covered.

---

## Staff Engineer Review — Gaps & Risks

| Area | Severity | Detail |
|------|----------|--------|
| **Not global optimization** | Medium | Sequential greedy; no backtracking, swaps, or route bundling. Label as “batch assign” not “optimize” in product copy if precision matters. |
| **Travel chaining unused in ranking** | Medium | `travelChainedMinutes` computed but not applied to score or calendar feasibility. |
| **Batch assign failure handling** | Medium | If `vendorServiceClient.assignTask` fails, plan still lists task as assigned and updates in-memory calendar. |
| **No batch notifications** | Low | Technicians not notified on batch assign (auto-assign does notify). |
| **`attempt_count` unused** | Low | Column exists; no retry / re-dispatch logic increments it. |
| **Analytics scalability** | Medium | `Pageable.unpaged()` loads all completed tasks — will degrade at volume. |
| **Hardcoded batch radius** | Low | 50 km not configurable via env or scheduling config. |
| **No admin UI wiring** | Medium | APIs exist; no `WFMApp` references to `/dispatch/*` found in repo. |
| **AI path divergence** | Low | Agent recommendations use separate candidate filtering, not `ConstraintBasedDispatcher`. |
| **Auth on dispatch APIs** | Info | JWT required — correct for production; ensure BFF/proxy passes tokens. |

---

## Recommended Next Steps

1. **Productize batch preview** — Wire `WFMApp` dispatch board to `GET /dispatch/tasks/pending` and `POST /dispatch/optimize` (dry-run then commit).
2. **Fix batch failure consistency** — On `assignTask` failure, add to `unassignableTaskIds` and skip in-memory booking update.
3. **Incorporate chained travel** — Add prior-task travel time to calendar window check and/or travel score.
4. **Externalize batch radius** — Align with `AUTO_ASSIGN_MAX_DISTANCE_KM` or scheduling config.
5. **Paginate analytics queries** — Use date-bounded repository methods with the `idx_task_instances_analytics` index.
6. **Notifications parity** — Call `notifyTaskAssigned` from `BatchDispatchService.executeAssignment`.
7. **Increment `attempt_count`** — On re-dispatch or failed assign retry flows.
8. **v2 optimizer** — Evaluate OR-Tools / time-window VRPTW if true route optimization is required.

---

## Quick Verification (local)

```bash
# Start stack
./scripts/dev-up.sh

# Login and obtain JWT
TOKEN=$(curl -s -X POST http://localhost:8080/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"admin123"}' | jq -r .token)

# Preview pending dispatch
curl -s -H "Authorization: Bearer $TOKEN" \
  http://localhost:8080/api/v1/dispatch/tasks/pending | jq

# Dry-run batch optimize
curl -s -X POST http://localhost:8080/api/v1/dispatch/optimize \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"dryRun": true}' | jq

# Scheduling KPIs
curl -s -H "Authorization: Bearer $TOKEN" \
  "http://localhost:8080/api/v1/analytics/scheduling" | jq
```

---

## Related Documentation

- [LLD — Scheduling Agent](../ai/LLD-scheduling-agent.md)
- [HLD — Agent Orchestration](../ai/HLD-agent-orchestration.md)
- [Architecture overview](../architecture/ARCHITECTURE.md)
