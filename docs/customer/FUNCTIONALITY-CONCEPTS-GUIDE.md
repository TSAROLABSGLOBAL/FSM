# Functionality & Concepts Guide

**Audience:** Business stakeholders, product owners, operations managers  
**Version:** 1.0 · August 2026  
**Scope:** wfmIntegrated field-service platform — concepts, roles, and end-to-end behaviour

---

## 1. Overview

The platform turns incoming service requests into completed field work. A request from a CRM, trouble-ticket system, appointment portal, or legacy OSS feed becomes a **work order**, is broken into **tasks** by a **BPMN workflow**, assigned to the right **technician**, executed in the field, and reported back to the originating system.

Three applications share one backend:

| Application | Users | Purpose |
|-------------|-------|---------|
| **WFMApp** | Dispatchers, planners, auditors | Command center — orders, dispatch, scheduling, audit |
| **WFMMobile** | Field technicians | Job queue, navigation, evidence capture, task completion |
| **WFMBackend** | Integrations (no UI) | APIs, workflow, assignment, CRM callbacks |

Optional capabilities — planning, inventory, AI photo validation, manual audit, closure gates — are enabled per deployment via configuration or BPMN process design, not hard-coded into every job.

---

## 2. Key concepts

| Term | Definition |
|------|------------|
| **Work order** | Master record for one piece of customer work, from intake to close |
| **Task** | A single executable step within a work order (e.g. install ONT, activate service) |
| **Process instance** | A running BPMN workflow tied to a work order |
| **BPMN workflow** | Executable diagram that creates tasks, runs automated steps, and branches at decision points |
| **Industry pack** | Pre-built BPMN template for a vertical (e.g. fibre install, plumbing, HVAC) |
| **Routing rule** | Maps order type or attributes → process key (e.g. `fiber_install_full`) |
| **Auto-assign** | Platform selects and assigns a technician without dispatcher input |
| **SLA deadline** | Contractual completion date/time for a job |
| **Operational phase** | Extended lifecycle stage beyond public task status (planning, assets, audit, inventory) |
| **Correlation ID** | Trace code that follows a request across all systems |
| **TMF697 / TMF621 / TMF646** | Telecom Open API standards for work orders, trouble tickets, and appointments |

---

## 3. User roles

| Role | Primary app | Responsibilities |
|------|-------------|------------------|
| **Dispatcher / operations manager** | WFMApp | Monitor queue, override assignments, run batch optimisation, handle exceptions |
| **Field technician** | WFMMobile | Accept jobs, travel, execute tasks, capture photos and notes, complete work |
| **Evidence auditor** | WFMApp (Manual Audit) | Review AI-flagged photos; approve, reject, or request retake |
| **Integration consumer** | External CRM/OSS | Send work requests; receive status callbacks |
| **Administrator** | WFMApp | BPMN definitions, industry packs, routing rules, territory setup |

---

## 4. End-to-end flow

```mermaid
flowchart TB
  A[Request arrives] --> B[Work order created]
  B --> C[BPMN process starts]
  C --> D[Tasks created]
  D --> E[Technician assigned]
  E --> F[Field execution]
  F --> G[Optional gates]
  G --> H[CRM updated]
  G --> H
```

### Step 1 — Request arrives

Requests enter via TMF Open APIs, simplified CRM webhooks, or legacy XML/OSM ingest. Each carries an external ID for deduplication and a correlation ID for tracing.

| Source | Example |
|--------|---------|
| CRM / sales order | Broadband installation order |
| Trouble ticket | Equipment fault or outage |
| Appointment booking | Customer-selected time slot |

### Step 2 — Work order created

The platform normalises the request into a work order containing: service description, customer location (address + coordinates), SLA deadline, priority, and customer reference. Duplicate external IDs are rejected.

### Step 3 — BPMN drives the job

A routing rule selects a process key. The workflow engine creates:

- **User tasks** — field steps the technician performs
- **Service tasks** — automated platform actions (assign, vision check, audit, inventory sync, CRM callback)
- **Gateways** — branch logic (skip audit, send fail to manual review, etc.)

Processes can be full (all gates) or lite (field tasks only). Gates are controlled in the BPMN diagram, not by global platform switches.

### Step 4 — Technician assigned

Auto-assign scores eligible technicians on skills match, distance (default radius 12 km), availability, workload, and SLA urgency. Hard filters eliminate unqualified or unavailable candidates; the highest score wins.

### Step 5 — Dispatcher review (optional)

The dispatch board shows all open tasks, recommended assignees, and SLA risk. Dispatchers can accept auto-assignments, preview batch optimisation in dry-run mode, or manually override.

### Step 6 — Technician notified

Assigned tasks appear in WFMMobile with address, work description, travel estimate, and instructions. Push notifications alert technicians on assignment.

### Step 7 — Field execution

Technicians progress through status: **assigned → accepted → traveling → arrived → in progress → completed**. They upload photos, notes, and documents. Completing a task unlocks the next step in the BPMN sequence.

### Step 8 — CRM updated

Status callbacks fire at milestones. TMF697 uses coarse states (`acknowledged`, `inProgress`, `completed`, `failed`, `cancelled`). Detailed FSM data — operational phase, audit outcome, asset refs, closure metadata, **territory** — travels in callback extensions when enrichment is enabled.

### Territory (WFM resolves, CRM learns via callbacks)

When the inbound order or ingest payload includes site geo (`location.lat` / `location.lng`, or root-level `latitude` / `longitude`), WFM resolves the WFM territory hierarchy and stores it on the work order. CRM does **not** need to send WFM region codes; it receives them in `workOrder.extensions.territory` on enriched callbacks. Use `regionCode` (e.g. `US-IL`) for coarse routing in CRM or downstream planners.

---

## 5. BPMN & industry packs

| Concept | Description |
|---------|-------------|
| **Process definition** | BPMN XML uploaded or selected from the catalogue |
| **Industry pack** | Bundled templates for a vertical (tasks, gateways, service tasks pre-wired) |
| **Routing rule** | Condition on order attributes → `process_key` |
| **Orchestration mode** | `blueprint` (Java gates only), `hybrid` (BPMN when opted in), `full` (always BPMN) |

Example process keys: `fiber_install_full` (planning → assets → field → audit → inventory → close), `fiber_install_lite` (field tasks only).

Service tasks commonly embedded in full processes:

| Service task | Action |
|--------------|--------|
| Auto-assign | Find and assign technician |
| Vision gate | Validate required photo slots |
| Evidence audit | AI rules check on photos |
| Inventory sync | Consume installed / return unused assets |
| Closure check | Evaluate completion gates |
| CRM callback | Push status to originating system |

---

## 6. Optional capability gates

These features are **off or bypassed by default**. Enable via environment config or include nodes in the BPMN process.

### Planning

When enabled for an activity type (e.g. `NETWORK_PLAN` on the BPMN **Design and network plan** task), the task waits in `planning_pending` until a network plan is ready. WFM does **not** send SMTP email itself — with `WFM_PLANNING_PROVIDER=http` it POSTs a JSON notify payload to your planner endpoint (`WFM_PLANNING_NOTIFY_URL`). Optional `WFM_PLANNING_NOTIFY_EMAIL` supplies a global recipient list at deploy time; production planners often leave this empty and route by `regionCode` / `territory` from the notify body instead.

A planner callback (`POST /integration/planner/plan-ready`) advances the task. Approved planning documents must follow naming convention ending in `_approved`.

### Inventory & assets

When inventory provider is active (`stub` for demo, `uim` for Oracle UIM):

1. **Search** — find devices by type/location  
2. **Reserve** — block stock for the job  
3. **Custody** — technician records collected / installed / returned / unavailable  
4. **Sync** — on task complete, mark installed or return unused in inventory  

Phase progresses: `asset_reservation_pending` → `assets_reserved` → field → `inventory_update_pending`.

### Evidence & AI vision

Technicians capture photos against defined slots (e.g. ONT installed, cable routing). The vision engine validates completeness and quality. When evidence audit is enabled, outcomes are `PASS`, `FAIL`, or `LOW_CONFIDENCE`. Non-pass routes to manual audit and blocks task completion.

### Manual audit

Auditors review flagged evidence in WFMApp:

| Decision | Effect |
|----------|--------|
| Approved | Technician may complete the task |
| Rejected | Task blocked; exception raised |
| Retake requested | Technician re-captures photos; AI re-runs |

### Closure policy

When enabled, completion gates check: evidence present, audit cleared, assets reconciled, inventory synced, and sibling tasks terminal. Blocked completions set `operational_phase=exception` with reason codes (e.g. `EVIDENCE_INCOMPLETE`).

---

## 7. Task status & operational phases

**Public status** is what technicians and dispatchers see:

`pending` · `assigned` · `accepted` · `traveling` · `arrived` · `in_progress` · `on_hold` · `completed` · `failed` · `cancelled`

**Operational phase** adds FSM depth for integrations and reporting:

| Phase | Meaning |
|-------|---------|
| `planning_pending` | Awaiting network plan |
| `asset_reservation_pending` | Awaiting inventory reservation |
| `assets_reserved` | Materials blocked for job |
| `evidence_uploaded` | Field photos captured |
| `ai_audit_pending` | Automated evidence check running |
| `manual_audit_pending` | Awaiting human review |
| `inventory_update_pending` | Inventory consume/return in progress |
| `exception` | Blocked — requires intervention |
| `completed` / `failed` / `cancelled` | Terminal |

Clients that do not use operational phases can ignore the field; CRM integrations map to coarse TMF states.

---

## 8. Two execution tracks

| Track | What runs | Typical use |
|-------|-----------|-------------|
| **Standard** | Request → assign → field → complete → CRM callback | Core dispatch demo, minimal config |
| **Full FSM** | Above + planning, assets, vision, AI audit, manual audit, inventory sync, closure gates | Production telecom install / repair |

Track selection is a BPMN and configuration choice, not a separate product.

---

## 9. Resilience & exceptions

| Scenario | Platform behaviour |
|----------|-------------------|
| BPMN engine unavailable | Falls back to predefined template tasks for the order type |
| No technician qualifies | Task stays unassigned; dispatcher handles manually |
| Inventory sync fails | Task blocked; retry via API or scheduled job |
| AI audit fails | Routes to manual audit queue or exception |
| Duplicate CRM request | Rejected — no second work order |
| Audit trail | Correlation ID + order/process/BPMN execution IDs in logs |

---

## 10. Flow summary

```
Customer request (CRM / ticket / booking / ingest)
        ↓
Work order (normalised, deduplicated)
        ↓
BPMN process (routing rule → process key)
        ↓
Service tasks: assign → [planning] → [assets] → field user tasks
        ↓
[Vision / AI audit / manual audit]
        ↓
[Inventory sync] → [closure check] → CRM callback → complete
```

Bracketed steps run only when configured in the process or environment.
