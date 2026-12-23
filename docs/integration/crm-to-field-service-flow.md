# From Customer Request to Field Technician: How It Works

**Audience:** Business stakeholders, product owners, operations managers
**Last updated:** August 2026

**How to test this flow end-to-end:** see [`fsm-e2e-functionality-test.md`](fsm-e2e-functionality-test.md) (Track A = Steps 1–8; Track B = full FSM gates).

---

## The Big Picture

When a customer calls to report a problem or schedule a service — whether through your company's CRM, a ticketing system, or a web portal — this platform automatically turns that request into a field service job and gets the right technician dispatched, often without any manual steps.

Here is the end-to-end journey.

---

## Step 1: The Request Arrives

A customer request can come in three ways:

| Source | Example |
|--------|---------|
| **CRM system** | A sales or service rep creates an order for a broadband installation |
| **Trouble ticket system** | A customer reports a broadband outage or equipment failure |
| **Appointment booking** | A customer self-selects a time slot through a portal |

The platform receives these as automatic notifications — no one needs to manually copy information across systems. Each request carries a unique tracking ID so it can be traced from start to finish.

---

## Step 2: The Request Is Translated into a Work Order

The platform understands several industry-standard message formats (TMF697, TMF621, TMF646 — these are international telecoms standards). Regardless of which format the CRM uses, the platform converts the incoming request into a **Work Order** — a structured record that includes:

- What needs to be done (e.g., "Install ONT and activate fiber broadband")
- Where (customer address with GPS coordinates)
- When it needs to be completed by (SLA deadline)
- How urgent it is (priority level)
- Who the customer is

If an identical request comes in twice, the system recognises the duplicate and does not create a second work order.

---

## Step 3: BPMN Starts and Drives the Job

Every work order (CRM, TMF697, OSM ingest, or API) starts the **same BPMN process**. Routing rules pick a process key — fibre installation uses `fiber_install_full`. The workflow engine then holds the token:

- **User tasks** become field jobs the technician sees (Install ONT, Activate service, Manual audit).
- **Service tasks** run in the platform (auto-assign, vision gate, AI evidence audit, inventory sync, closure check, CRM callback).
- **Exclusive gateways** choose the path from process variables — for example skip audit when it is not required, or send a fail to manual review instead of inventory.

A lighter process (`fiber_install_lite`) is field-only: two technician tasks, gates off. Businesses that do not want audit or inventory omit those nodes (or skip them with a gateway) rather than flipping a global platform switch.

Cutover is gradual via `BPMN_ORCHESTRATION_MODE`: `blueprint` keeps the old “task list + Java gates” behaviour; `hybrid` (default) runs workers and gateways when the process opts in; `full` always evaluates the diagram.

---

## Step 4: The Right Technician Is Assigned

Once tasks are created, the platform finds the best-available technician automatically. It scores every eligible technician against a set of rules:

**Hard rules (a technician must pass all of these):**
- Has the required skills for the job
- Is available during the job's time window
- Is within a reasonable travel distance (default: 50 km)
- Has capacity (not already fully booked)

**Scoring factors (used to rank the qualifying technicians):**
- How well their skills match this specific job
- How close they are (less travel time = higher score)
- Their current workload (a lightly loaded technician ranks higher)
- How urgent the job is relative to the SLA deadline

The technician with the highest score is assigned. This happens in seconds, and in most cases requires no human input.

---

## Step 5: The Dispatcher Can Review or Override

Dispatch managers see all pending and assigned jobs on the **WFMApp Dispatch Board** — a web-based dashboard showing:

- Every open task, its priority, and SLA deadline
- Which technician is recommended (with a confidence score)
- Each technician's current availability and workload

Dispatchers can:
- **Let the system run automatically** — assignments are already done
- **Run a batch optimisation** in dry-run mode to preview all planned assignments before committing
- **Manually override** any assignment if circumstances require it (e.g., a technician called in sick)

---

## Step 6: The Technician Is Notified

The moment a task is assigned, the technician receives a notification on their mobile app (WFMMobile). The notification includes:

- Job address and customer name
- What work needs to be done
- Estimated travel time
- Any special instructions

The technician can see their full job queue, update job status, add notes, and upload photos or documents from the field — all from their phone.

---

## Step 7: Work Is Completed in the Field

As the technician works through the job:

- Each task is marked **In Progress** → **Completed** in real time
- The system automatically unlocks the next task in the sequence (following the BPMN workflow)
- Any uploaded documents or notes are attached to the work order

---

## Step 8: The CRM Is Updated Automatically

The platform keeps the originating CRM or ticketing system informed throughout the job. Status updates are sent back automatically at key milestones. TMF697 `state` stays coarse (`acknowledged` / `inProgress` / `completed` / `failed` / `cancelled`); fine-grained FSM phases and closure metadata travel in `workOrder.extensions`.

| Milestone | TMF state | Extensions (when enrichment on) |
|-----------|-----------|----------------------------------|
| Work order accepted | `acknowledged` | `vendor`, **`territory`** (when geo resolved) |
| Assets reserved | `acknowledged` | `operationalPhase=assets_reserved`, reservation refs |
| First task started | `inProgress` | (once per WO) |
| Manual audit pending | `inProgress` | `operationalPhase`, audit fields |
| Inventory / closure exception | `failed` | `operationalPhase=exception`, closure / inventory fields |
| All tasks complete | `completed` | completion summary, audit, inventory sync, document refs, reservation IDs |

Enrichment is controlled by `wfm.integration.crm.enrichment-enabled` (default true). `CRM_VENDOR=siebel` is a config label alias only — the same HTTP callback adapter is used.

### Territory resolution (Option A — WFM owns region codes)

CRM / OSS typically provides **address and/or coordinates**; it does not need WFM branch or area codes in the inbound payload. On order create or ingest, WFM:

1. Reads lat/lng from `payload.location` (or equivalent nested geo fields).
2. Resolves PostGIS boundaries (`territory_countries` → `states` → `cities` → `branches` → `areas`).
3. Stores the result on `order.payload.territory`.
4. Publishes the same object in CRM callback `workOrder.extensions.territory`.

Example extension block:

```json
"territory": {
  "countryCode": "US",
  "stateCode": "IL",
  "cityName": "Chicago",
  "branchCode": "CHI-SOUTH",
  "areaCode": "CHI-SW",
  "regionCode": "US-IL"
}
```

Territory admin APIs live under `GET /territories/*` (seeded sample data includes Chicago / Illinois for demo coords `41.878876, -87.635915`).

---

## What Happens If Something Goes Wrong

The platform is designed with resilience in mind:

- If the workflow engine is unavailable, the system falls back to a predefined set of tasks for each job type
- If no technician can be auto-assigned (e.g., no one is available), the job sits in a pending queue for a dispatcher to handle manually
- Every step generates an audit trail — including which system sent the request, when, and what decisions were made — identifiable by a **correlation ID** plus `orderId`, `processInstanceId`, and BPMN `executionId` in backend logs

---

## Summary: The Flow at a Glance

```
Customer request (CRM / ticket / booking portal)
        ↓
Work Order (TMF / ingest / API)
        ↓
BPMN process starts (process_key from routing rules)
        ↓
Service tasks: auto-assign → (field user tasks) → vision / AI audit
        ↓
Gateways: skip audit or send fail to manual review
        ↓
Inventory sync → closure check → CRM callback → end
```

---

## Key Concepts — Plain Language Glossary

| Term | What it means |
|------|---------------|
| **Work Order** | The master record for a piece of customer work, from request to completion |
| **Task** | A single step within a work order (e.g., "Install hardware") |
| **BPMN Workflow** | The executable diagram that creates the job, unlocks the next step, runs assign/audit/assets/closure/CRM as service tasks, and branches at gateways |
| **Auto-assign** | The platform selecting and assigning a technician without human input |
| **SLA Deadline** | The date/time by which a job must be completed (contractual obligation) |
| **Correlation ID** | A unique tracking code that follows a request through every system for audit and debugging |
| **TMF697 / TMF621 / TMF646** | International telecoms industry standards for exchanging work order, trouble ticket, and appointment data |
| **Dry Run** | A preview mode — shows what assignments *would* be made, without actually making them |

---

## Appendix: Operational phases (additive lifecycle)

Public **status** values (`pending`, `assigned`, `traveling`, `arrived`, `in_progress`, `completed`, …) remain the technician- and dispatcher-facing vocabulary. Beside status, work orders and tasks also expose an additive **`operational_phase`** used for the longer FSM sequence (planning → assets → field → evidence → audit → inventory → close).

| Phase | Typical meaning | Coarse public status | TMF697 CRM state |
|-------|-----------------|----------------------|------------------|
| `planning_pending` | Awaiting planning / BoM (default for new `pending` work) | `pending` | `acknowledged` |
| `asset_reservation_pending` | Awaiting inventory reservation | `pending` | `acknowledged` |
| `assets_reserved` | Materials reserved | `pending` | `acknowledged` |
| `assigned` / `accepted` / `traveling` / `arrived` / `in_progress` / `on_hold` | Field execution (mirrors status) | same | `inProgress` |
| `unassigned` | Needs dispatcher attention | `unassigned` | `acknowledged` |
| `evidence_uploaded` | Structured evidence captured (post-field) | `in_progress` | `inProgress` |
| `ai_audit_pending` | Waiting for automated evidence audit | `in_progress` | `inProgress` |
| `manual_audit_pending` | Waiting for human evidence review | `in_progress` | `inProgress` |
| `inventory_update_pending` | Consume/return inventory outstanding | `in_progress` | `inProgress` |
| `completed` / `failed` / `cancelled` / `rejected` | Terminal (mirrors status) | same | `completed` / `failed` / `cancelled` / `acknowledged` |
| `exception` | Operational exception path | `failed` | `failed` |

Clients that do not understand a phase may ignore `operational_phase`. CRM integrations keep using the coarse TMF697 states via `Tmf697StateMapper` (status or phase → CRM vocabulary).

### Closure gates (task + WO close)

Central **`ClosurePolicy`** (`wfm.fsm.closure`, off by default via `WFM_CLOSURE_ENABLED=false`) evaluates gates before a task is marked completed and before a process/order auto-closes:

| Gate | Flag | Default | Behaviour when enabled |
|------|------|---------|------------------------|
| Evidence | `require-evidence` | true | Re-runs `EvidenceValidationService` (still respects `wfm.fsm.evidence.validation-enabled`) |
| Audit clearance | `require-audit-clearance` | true | AI `PASS` or manual `approved` when evidence-audit is on |
| Assets reconciled | `require-assets-reconciled` | false | Every reservation installed/returned/released/unavailable |
| Inventory sync | `require-inventory-sync` | true | `output_data.inventory_sync.status` is `synced` or `skipped` (inventory provider on) |
| Sibling tasks | `require-sibling-tasks-terminal` | true | Process/order close only when all sibling tasks are terminal |
| External test results | `require-external-results` | false | Acceptance-task and work-order close require every mapped evidence slot to have a `linked` result on the same work order and task with status `passed`. `failed` and `error` block with `EXTERNAL_RESULT_FAILED`; a missing result blocks with `EXTERNAL_RESULT_MISSING`. |

Blocked completions set `operational_phase=exception` and `output_data.closure_hold.reason_codes` (e.g. `EVIDENCE_INCOMPLETE`, `ASSETS_NOT_RECONCILED`, `EXTERNAL_RESULT_MISSING`). Status **`waived`** counts as terminal when `allow-waived-tasks=true` (default). Closure evaluations are recorded in `closure_audit_events`.

---

## Planning providers

Field service core talks to a pluggable **PlanningSystem** port — not a hardcoded planner product.

| Provider (`wfm.integration.planning.provider`) | When to use |
|-----------------------------------------------|-------------|
| `noop` (default) | No external notify; enabled activity types still enter `planning_pending` until plan approval |
| `http` | Generic HTTP notify to any planner + callback to `POST /integration/planner/plan-ready` |

Opt in by activity type via `wfm.integration.planning.enabled-activity-types` (empty list = never require planning). When planning is required, the task stays in `planning_pending` until an `_approved` planning document is registered or a plan-ready callback advances it to `asset_reservation_pending` (or `exception` if rejected).

**Closed planning loop** (matches the FSM sequence diagram):

1. **Design & network plan** task created → `planning_pending` + HTTP notify (`emailRecipients` when `WFM_PLANNING_NOTIFY_EMAIL` is set).
2. Planner uploads `{workOrderId}_{taskId}_planning_v{n}_approved.pdf` to SharePoint (or calls attach API).
3. WFM detects approval via **any** of:
   - `POST /task-instances/{taskId}/planning-documents` (attach with valid nomenclature)
   - `POST /integration/sharepoint/planning-uploaded` (SharePoint/middleware webhook)
   - Poll of `WFM_SHAREPOINT_LOCAL_PATH` when `WFM_PLANNING_SHAREPOINT_INGEST=true`
   - `POST /integration/planner/plan-ready` with `approvalStatus=approved`
4. When `WFM_PLANNING_AUTO_ADVANCE=true` (default), WFM completes the design BPMN task and unlocks **BOM / asset reservation**.
5. Manual `completeTask` on a planning step while still `planning_pending` returns **409**.

| Env var | Default | Purpose |
|---------|---------|---------|
| `WFM_PLANNING_AUTO_ADVANCE` | `true` | Complete design task after approved doc / plan-ready |
| `WFM_PLANNING_SHAREPOINT_INGEST` | `true` | Poll local SharePoint folder for `_approved` files |
| `WFM_PLANNING_SHAREPOINT_POLL_MS` | `30000` | Poll interval (ms) |

**HTTP notify contract** (`WFM_PLANNING_PROVIDER=http`, `WFM_PLANNING_NOTIFY_URL` set):

| Field | Description |
|-------|-------------|
| `eventType` | Always `planningRequired` |
| `workOrderId`, `taskId`, `activityType` | Job context |
| `siteLocation` | Lat/lng / address from task or order |
| `territory`, `regionCode` | WFM-resolved region (same shape as CRM `extensions.territory`) |
| `emailRecipients` | From `WFM_PLANNING_NOTIFY_EMAIL` when configured |
| `emailSubject` | From `WFM_PLANNING_EMAIL_SUBJECT` template |
| `callbackPath` | Planner returns plan via `POST /integration/planner/plan-ready` |

WFM does not send SMTP; the planner (or middleware) delivers email using `emailRecipients` and/or routes by `regionCode`.

**HTTP notify contract** (`WFM_PLANNING_PROVIDER=http`, `WFM_PLANNING_NOTIFY_URL` set):

| Field | Description |
|-------|-------------|
| `eventType` | Always `planningRequired` |
| `workOrderId`, `taskId`, `activityType` | Job context |
| `siteLocation` | Lat/lng / address from task or order |
| `territory`, `regionCode` | WFM-resolved region (same shape as CRM `extensions.territory`) |
| `emailRecipients` | From `WFM_PLANNING_NOTIFY_EMAIL` when configured |
| `emailSubject` | From `WFM_PLANNING_EMAIL_SUBJECT` template |
| `callbackPath` | Planner returns plan via `POST /integration/planner/plan-ready` |

WFM does not send SMTP; the planner (or middleware) delivers email using `emailRecipients` and/or routes by `regionCode`.

### Document store providers

Planning (and related) documents attach through a pluggable **DocumentStore** port:

| Provider (`wfm.integration.documents.provider`) | Behavior |
|-----------------------------------------------|----------|
| `local` (default) | Metadata in `task_documents`; optional bytes under local task storage |
| `sharepoint` | Registers with SharePoint HTTP API, stores `external_ref` + browse URL |

**Nomenclature validation** (config `wfm.integration.documents.nomenclature`) applies when attaching planning docs via `POST /task-instances/{id}/planning-documents`. Default pattern: `{workOrderId}_{taskId}_{docType}_v{n}_approved` (stem must end with `_approved`). Invalid names are rejected (HTTP 409); the task stays in `planning_pending` (or moves to `exception` if already past planning). Only names ending in `_approved` are listed/shown in the app. Technician photo uploads are unchanged and are not subject to this rule.

### Inventory / asset reservation

Assets are reserved through a pluggable **InventoryClient** port:

| Provider (`wfm.integration.inventory.provider`) | Behavior |
|-----------------------------------------------|----------|
| `noop` (default) | Search/reserve disabled; mobile reserve UI hidden |
| `stub` | In-memory catalog for local demos |
| `uim` | Oracle UIM resource inventory HTTP (WireMock stubs under `mocks/mappings/uim/`) |

APIs: `GET /api/v1/inventory/devices/search`, `POST /task-instances/{id}/assets/reserve`, `GET /task-instances/{id}/assets`. Successful reserve advances `operational_phase` to `assets_reserved`.

### Inventory consume / return (task complete)

After evidence (and AI/manual audit when enabled) clears, `ProcessService.completeTask` calls **`AssetInventorySyncService`**:

| Line condition | Inventory action |
|----------------|------------------|
| Reserved / collected / installed (not returned) | `InventoryClient.consumeInstall` — UIM `PATCH physicalDevice` → `lifecycleState=INSTALLED` |
| Custody/status `returned` | `InventoryClient.returnUnused` (unreserve) |

Phase advances to `inventory_update_pending` during sync. On failure: `operational_phase=exception`, `output_data.inventory_sync.exception_code=inventory_sync_exception`, task stays incomplete (HTTP 409). Retry via `POST /task-instances/{id}/inventory-sync/retry` or the scheduled job (`wfm.integration.inventory.retry-enabled`, default true every 5 min). Cancel releases open reservations. WFMApp **Inventory** shows live `GET /api/v1/inventory/reservations` (Flyway V29 sync columns).

### Asset custody / serial tracking

After reservation, technicians record custody events against each line:

| Event | Meaning |
|-------|---------|
| `issued` / `collected` | Asset picked up; optional confirmed serial |
| `returned` | Returned unused |
| `installed` | Installed on site (also auto-synced from evidence `installed_serials` on task complete) |
| `unavailable` | Not found at collection — stub/UIM suggests alternate stock locations, or sets `reschedule_suggested` and `operational_phase=exception` when none |

APIs: `POST /task-instances/{id}/assets/{reservationId}/custody`, `GET /task-instances/{id}/assets/custody-events`, alias `POST /api/v1/inventory/tasks/{id}/devices/{reservationId}/confirm` (defaults to `collected`). Events persist in `asset_custody_events`; reservation rows expose `custody_status` and `confirmed_serial_number`.

### Evidence AI audit

Photo / rule validation runs through the vision stack (`/api/v1/vision/...`, DemoVisionProvider) and is exposed to task completion as an **EvidenceAuditClient** port:

| Config | Behavior |
|--------|----------|
| `wfm.integration.evidence-audit.enabled=false` (default) | Auto-PASS; completion never blocked by AI audit |
| `enabled=true`, `provider=local` | In-process `TaskEvaluationService` (rules + decision policy) |
| `provider=http` | Remote auditor via `wfm.integration.evidence-audit.http.*` |

Outcomes: `PASS` | `FAIL` | `LOW_CONFIDENCE` (vision `SUPERVISOR_REVIEW` / low confidence). Non-PASS sets `operational_phase=manual_audit_pending` and blocks complete (HTTP 409). Manual approve/reject UI is PR11.

### Manual evidence audit

Auditors clear the AI hold via WFMApp **Manual Audit** (`/manual-audit`):

| Decision | Effect |
|----------|--------|
| `approved` | Phase → `evidence_uploaded`; technician may complete; AI audit skipped on next complete |
| `rejected` | Phase → `exception`; completion blocked; technician notified |
| `retake_requested` | Phase → `evidence_uploaded`; clears prior `evidence_audit`; next complete re-runs AI audit |

APIs: `GET /audit/manual-queue`, `POST /audit/manual-queue/{taskId}/decide` (reason required), `GET .../decisions`. Decisions persist in `manual_audit_decisions` (Flyway V28).
