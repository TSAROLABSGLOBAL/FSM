# FSM End-to-End Functionality Test Guide

**Audience:** QA, developers, demos  
**Maps to:** [`crm-to-field-service-flow.md`](crm-to-field-service-flow.md) (Steps 1–8) plus operational phases from the FSM sequence gaps (planning → assets → field → evidence → audit → inventory → close → CRM enrichment)  
**Branch under test:** `feature/fsm-e2e-sequence-gaps` (or `main` once merged)

---

## 1. Flow under test

```mermaid
flowchart TB
  subgraph inbound["Steps 1–2 — Request → Work Order"]
    CRM[CRM / ticket / booking]
    WO[FSM Work Order]
    CRM -->|TMF697 / webhook| WO
  end

  subgraph decompose["Step 3 — Tasks"]
    WO --> BPMN[BPMN process start]
    BPMN --> Workers[Service tasks: assign / vision / audit / inventory / closure / CRM]
    Workers --> Field[User tasks in the field]
  end

  subgraph assign["Steps 4–6 — Assign and notify"]
    Field --> Auto[Auto-assign / dispatcher]
    Auto --> Mobile[Technician notified]
  end

  subgraph field["Step 7 — Field execution"]
    Mobile --> Travel[traveling → arrived → in_progress]
    Travel --> Evidence[Evidence + photos]
  end

  subgraph ops["Extended FSM — optional gates"]
    Evidence --> Audit[AI / manual audit]
    Audit --> Assets[Asset reserve / custody]
    Assets --> InvSync[Inventory consume/return]
    InvSync --> Close[Closure gates]
  end

  subgraph crmOut["Step 8 — CRM sync"]
    Close --> CB[CRM callbacks + extensions]
    Travel --> CB
  end
```

| Flow diagram step | What you verify |
|-------------------|-----------------|
| **1** Request arrives | CRM (or TMF) create accepted; correlation ID recorded |
| **2** Translated to work order | FSM order + `external_id` = CRM id; no duplicate |
| **3** Broken into tasks | Process starts via `executeProcess`; first user task (and drained service tasks) from BPMN |
| **4** Technician assigned | Hard rules + assignee on task |
| **5** Dispatcher review | WFMApp order/dispatch shows WO (optional override) |
| **6** Technician notified | Assignment present; mobile queue (optional) |
| **7** Field complete | Status chain + complete; next task unlocks |
| **8** CRM updated | Callbacks with TMF `state` + optional `extensions` |

**Two tracks**

| Track | Goal | Feature flags |
|-------|------|---------------|
| **A — Happy path** | Flow Steps 1–8 with defaults | Inventory/audit/closure off |
| **B — Full FSM** | Same flow + assets, custody, evidence, audit, inventory, closure, enriched CRM | Flags in §3 |

Related shorter guides: [CRM TMF697 functionality test](crm-tmf697-functionality-test.md) · [CRM TMF697 runbook](crm-tmf697-poc-runbook.md)

---

## 2. Prerequisites

```bash
cp .env.sample .env   # once
./scripts/dev-up-postgres.sh
./scripts/seed-postgres.sh
./scripts/dev-run-backend.sh          # :8080

# Mock CRM + UIM/BPMN stubs (WireMock :9090)
docker compose --profile mocks up -d mock-gateway

# Optional UI
cd WFMApp && npm run dev              # :3000
# Optional mobile: cd WFMMobile && npm start
```

Health:

```bash
curl -sf http://localhost:8080/actuator/health
curl -sf http://localhost:9090/__admin/health
```

Shell vars (use a **unique** CRM order id each run):

```bash
export WFM_URL=http://localhost:8080
export CRM_URL=http://localhost:9090
export CRM_ORDER_ID="CRM-E2E-$(date +%s)"
export CORRELATION_ID="corr-${CRM_ORDER_ID}"

export TOKEN=$(curl -s -X POST "$WFM_URL/auth/login" \
  -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"Admin@2026!"}' \
  | python3 -c "import sys,json; d=json.load(sys.stdin); print(d.get('access_token') or d.get('token') or '')")
echo "TOKEN length: ${#TOKEN}"
```

| Role | Login | Notes |
|------|-------|-------|
| Admin / dispatcher | `admin` / `Admin@2026!` | Also `admin@wfm.com` / `admin123` |
| Technician | email from `docs/seeded-technician-credentials.csv` | Password `tech123` (or `SEEDED_TECHNICIAN_PASSWORD`) |

---

## 3. Feature flag matrix (Track B)

Restart the backend after changing env. Defaults keep Track A simple.

| Capability | Env | Track A | Track B (recommended) |
|------------|-----|---------|------------------------|
| Inventory reserve/sync | `WFM_INVENTORY_PROVIDER` | `noop` | `stub` |
| Evidence validation | `WFM_EVIDENCE_VALIDATION_ENABLED` | `false` | `true` |
| Evidence AI audit | `WFM_EVIDENCE_AUDIT_ENABLED` | `false` | `true` (local provider) |
| Closure gates | `WFM_CLOSURE_ENABLED` | `false` | `true` |
| Closure: assets reconciled | `WFM_CLOSURE_REQUIRE_ASSETS` | — | `true` if inventory on |
| CRM enrichment | `CRM_CALLBACK_ENRICHMENT_ENABLED` | `true` | `true` |
| CRM callbacks | `CRM_CALLBACK_ENABLED` / `CRM_CALLBACK_URL` | on → `:9090` | same |
| Planning | `WFM_PLANNING_PROVIDER` | `noop` | `noop` unless testing planning |
| BPMN orchestration | `BPMN_ORCHESTRATION_MODE` | `hybrid` | `full` (workers + gateway eval) |
| Fibre process | routing `fiber:installation` | `fiber_install_full` | same (lite = `fiber_install_lite` for field-only) |
| AI scheduling | `WFM_AI_ENABLED` | `false` | `false` for this guide |

Example Track B overrides (export before `dev-run-backend.sh`, or put in `.env`):

```bash
export WFM_INVENTORY_PROVIDER=stub
export WFM_EVIDENCE_VALIDATION_ENABLED=true
export WFM_EVIDENCE_AUDIT_ENABLED=true
export WFM_EVIDENCE_AUDIT_PROVIDER=local
export WFM_CLOSURE_ENABLED=true
export WFM_CLOSURE_REQUIRE_ASSETS=true
export CRM_CALLBACK_ENRICHMENT_ENABLED=true
export CRM_CALLBACK_URL=http://localhost:9090/crm/api/v1/workOrderStatusCallback
export BPMN_ORCHESTRATION_MODE=full
```

---

## 4. Track A — Happy path (Steps 1–8)

### Step 1 — Request arrives (CRM)

```bash
curl -s -X POST "$CRM_URL/crm/api/v1/customerOrders" \
  -H 'Content-Type: application/json' \
  -d "{
    \"crmOrderId\": \"$CRM_ORDER_ID\",
    \"product\": \"BroadbandInstallation\",
    \"customerName\": \"Jane Doe\",
    \"customerId\": \"CUST-E2E-001\",
    \"address\": \"233 S Wacker Dr, Chicago\",
    \"latitude\": 41.878876,
    \"longitude\": -87.635915,
    \"priority\": \"2\",
    \"correlationId\": \"$CORRELATION_ID\"
  }" | python3 -m json.tool
sleep 3
```

**Pass**
- [ ] CRM accepts create
- [ ] Correlation id set for the run

**Fallback** if webhook did not fire:

```bash
curl -s -X POST "$WFM_URL/integration/crm/orders" \
  -H 'Content-Type: application/json' \
  -H "X-Correlation-Id: $CORRELATION_ID" \
  -d "{
    \"eventType\": \"orderCreated\",
    \"crmOrderId\": \"$CRM_ORDER_ID\",
    \"product\": \"BroadbandInstallation\",
    \"customerName\": \"Jane Doe\",
    \"customerId\": \"CUST-E2E-001\",
    \"address\": \"233 S Wacker Dr, Chicago\",
    \"latitude\": 41.878876,
    \"longitude\": -87.635915,
    \"priority\": \"2\",
    \"correlationId\": \"$CORRELATION_ID\"
  }" | python3 -m json.tool
```

---

### Step 2 — Translated into a work order

```bash
curl -s "$WFM_URL/orders/$CRM_ORDER_ID" | python3 -m json.tool

export WORK_ORDER_ID=$(curl -s "$WFM_URL/orders/$CRM_ORDER_ID" \
  | python3 -c "import sys,json; print(json.load(sys.stdin).get('id',''))")
echo "WORK_ORDER_ID=$WORK_ORDER_ID"
```

**Pass**
- [ ] Order exists; `external_id` / external id matches `$CRM_ORDER_ID`
- [ ] `operational_phase` present (often `planning_pending` / pending-family)
- [ ] Re-POST same CRM id does not create a second WO (duplicate guard)

**CRM callback (create)**

```bash
curl -s "$WFM_URL/integration/crm/events?crmOrderId=$CRM_ORDER_ID" | python3 -m json.tool
# or WireMock:
curl -s "$CRM_URL/__admin/requests" | python3 -c "
import sys,json
reqs=json.load(sys.stdin).get('requests',[])
for r in reqs:
  u=(r.get('request') or {}).get('url','')
  if 'workOrderStatusCallback' in u:
    print((r.get('request') or {}).get('body','')[:400]); print('---')
"
```

- [ ] Outbound `workOrderCreateEvent` with `state=acknowledged`

---

### Step 3 — Work broken into tasks

```bash
curl -s "$WFM_URL/orders/$WORK_ORDER_ID/details" | python3 -m json.tool

curl -s "$WFM_URL/orders/$WORK_ORDER_ID/details" | python3 -c "
import sys,json
d=json.load(sys.stdin)
for pi in d.get('process_instances',[]):
  print('process', pi.get('id'), pi.get('status'))
  for t in pi.get('tasks',[]):
    print(' ', t.get('id'), t.get('name'), t.get('status'), t.get('operational_phase'))
"
```

**Pass**
- [ ] ≥1 process instance
- [ ] ≥1 sequenced tasks (broadband install template)
- [ ] Task order respected later (cannot complete task 2 before task 1)

**UI:** `http://localhost:3000/orders/$WORK_ORDER_ID`

---

### Step 4 — Right technician assigned

```bash
curl -s "$WFM_URL/orders/$WORK_ORDER_ID/details" | python3 -c "
import sys,json
d=json.load(sys.stdin)
for pi in d.get('process_instances',[]):
  for t in pi.get('tasks',[]):
    print(t.get('id'), t.get('status'),
          t.get('assigned_technician_id') or t.get('assignedTechnicianId'))
"
```

Capture first open task:

```bash
export TASK_ID=$(curl -s "$WFM_URL/orders/$WORK_ORDER_ID/details" | python3 -c "
import sys,json
d=json.load(sys.stdin)
for pi in d.get('process_instances',[]):
  for t in pi.get('tasks',[]):
    if t.get('status') not in ('completed','cancelled'):
      print(t.get('id')); raise SystemExit
")
echo "TASK_ID=$TASK_ID"
```

**Pass**
- [ ] At least one open task has `assigned_technician_id`
- [ ] Assignee is a seeded Chicago-area tech when seed data is present

---

### Step 5 — Dispatcher review / override (optional)

**UI:** Dispatch / order page — confirm recommended assignee; optionally reassign with reason (assignment audit).

```bash
# Replace TECH_ID with a real seeded technician id
export TECH_ID=$(curl -s "$WFM_URL/orders/$WORK_ORDER_ID/details" | python3 -c "
import sys,json
d=json.load(sys.stdin)
for pi in d.get('process_instances',[]):
  for t in pi.get('tasks',[]):
    tid=t.get('assigned_technician_id') or t.get('assignedTechnicianId')
    if tid: print(tid); raise SystemExit
")

curl -s -X PUT "$WFM_URL/task-instances/$TASK_ID" \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d "{
    \"status\": \"assigned\",
    \"assigned_technician_id\": \"$TECH_ID\",
    \"assignment_reason\": \"E2E dispatcher override\",
    \"assignment_source\": \"manual\",
    \"assignment_actor\": \"admin@company.com\"
  }" | python3 -m json.tool

curl -s "$WFM_URL/task-instances/$TASK_ID/assignment-history" \
  -H "Authorization: Bearer $TOKEN" | python3 -m json.tool
```

**Pass**
- [ ] Override visible in history with reason
- [ ] Dry-run / batch assign on scheduling UI works if you use that path

---

### Step 6 — Technician notified

**API:** task shows assignee.  
**Mobile (optional):** log in as seeded tech → task appears in queue.  
**Pass**
- [ ] Assignee matches intended tech
- [ ] (Optional) Push/in-app notification when Expo configured

---

### Step 7 — Work completed in the field

#### 7a Field status chain

```bash
for STATUS in traveling arrived in_progress; do
  echo "→ $STATUS"
  curl -s -X PUT "$WFM_URL/task-instances/$TASK_ID" \
    -H "Authorization: Bearer $TOKEN" \
    -H 'Content-Type: application/json' \
    -d "{\"status\":\"$STATUS\"}" | python3 -c "
import sys,json
t=json.load(sys.stdin)
print(t.get('status'), t.get('operational_phase'))
"
done
```

**Pass**
- [ ] Transitions succeed in order
- [ ] First field start emits CRM `inProgress` once (check events / WireMock)
- [ ] Invalid jump rejected if graph enforced

#### 7b Complete task (Track A — thin payload)

```bash
curl -s -X POST "$WFM_URL/task-instances/$TASK_ID/complete" \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"output_data":{"result":"installed"},"notes":"E2E Track A complete"}' \
  | python3 -m json.tool
```

Complete remaining open tasks the same way (sequence may block until priors are done).

**Pass**
- [ ] Task `status=completed`
- [ ] Next task becomes completable
- [ ] When all tasks terminal → process + order complete

#### 7c Reject → reassign (optional negative)

On a **fresh** assigned task (not the one you already completed):

```bash
curl -s -X PUT "$WFM_URL/task-instances/$TASK_ID" \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"status":"rejected","notes":"E2E reject"}' | python3 -m json.tool
```

**Pass**
- [ ] Prior tech released; auto-reassign attempted or escalation notified

---

### Step 8 — CRM updated

```bash
curl -s "$CRM_URL/crm/api/v1/customerOrders/$CRM_ORDER_ID" | python3 -m json.tool
curl -s "$WFM_URL/integration/crm/orders/$CRM_ORDER_ID" | python3 -m json.tool
```

**Pass**
- [ ] Sync read model shows FSM WO id + status toward `completed`
- [ ] WireMock received `workOrderStateChangeEvent` with TMF `state` (`inProgress`, then `completed`)
- [ ] With enrichment on: `event.workOrder.extensions` may include `vendor`, `operationalPhase`, `completionSummary`, etc.

---

## 5. Track B — Full FSM sequence (same flow + gates)

Run Track A through Step 6, then replace Step 7 with the following. Flags from §3 must be on.

### B1 — Asset reservation

```bash
curl -s "$WFM_URL/api/v1/inventory/devices/search?partNumber=ONT-3200" \
  -H "Authorization: Bearer $TOKEN" | python3 -m json.tool

curl -s -X POST "$WFM_URL/task-instances/$TASK_ID/assets/reserve" \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{
    "external_resource_id": "stub-ont-001",
    "resource_type": "PhysicalDevice",
    "part_number": "ONT-3200",
    "serial_number": "SN-STUB-001",
    "collection_location": "WAREHOUSE-CENTRAL",
    "quantity": 1
  }' | python3 -m json.tool

export RESERVATION_ID=$(curl -s "$WFM_URL/task-instances/$TASK_ID/assets" \
  -H "Authorization: Bearer $TOKEN" \
  | python3 -c "import sys,json; a=json.load(sys.stdin).get('assets') or []; print(a[0]['id'] if a else '')")
echo "RESERVATION_ID=$RESERVATION_ID"
```

**Pass**
- [ ] `operational_phase` → `assets_reserved`
- [ ] CRM milestone callback with `extensions.operationalPhase=assets_reserved` (TMF state still coarse)
- [ ] WFMApp **Inventory** live reservations shows the row

### B2 — Custody / serials

```bash
curl -s -X POST "$WFM_URL/task-instances/$TASK_ID/assets/$RESERVATION_ID/custody" \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{
    "event_type": "collected",
    "serial_number": "SN-STUB-001",
    "location": "WAREHOUSE-CENTRAL",
    "actor": "tech-e2e"
  }' | python3 -m json.tool

curl -s -X POST "$WFM_URL/task-instances/$TASK_ID/assets/$RESERVATION_ID/custody" \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"event_type":"installed","serial_number":"SN-STUB-001","actor":"tech-e2e"}' \
  | python3 -m json.tool
```

**Pass**
- [ ] Custody events listed under `/assets/custody-events`
- [ ] Reservation shows `custody_status` / `confirmed_serial_number`

### B3 — Field statuses then structured evidence complete

Advance `traveling` → `arrived` → `in_progress` as in §4 Step 7a.

```bash
curl -s -X POST "$WFM_URL/task-instances/$TASK_ID/complete" \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{
    "notes": "E2E Track B install",
    "output_data": {
      "result": "installed",
      "evidence": {
        "photos": ["doc-photo-1"],
        "installed_serials": ["SN-STUB-001"],
        "materials_used": [{"part_number":"ONT-3200","quantity":1,"unit":"ea"}],
        "test_results": [{"name":"optical_power","value":"-18.2","passed":true}],
        "customer_acknowledgement": {"name":"Jane Doe","signed_at":"2026-08-05T15:00:00Z"}
      }
    }
  }' | python3 -m json.tool
```

**Pass if audit off / PASS**
- [ ] Complete succeeds; inventory sync in `output_data.inventory_sync` (`synced` or `skipped`)
- [ ] Reservation status `consumed` (or returned if custody was `returned`)

**Pass if AI audit FAIL / LOW_CONFIDENCE**
- [ ] HTTP 409; `operational_phase=manual_audit_pending`
- [ ] CRM milestone for audit pending
- [ ] Continue B4

Incomplete evidence (negative):

```bash
curl -s -o /tmp/e2e-ev.json -w "%{http_code}" -X POST "$WFM_URL/task-instances/$TASK_ID/complete" \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"output_data":{"evidence":{}},"notes":"missing"}'
echo; cat /tmp/e2e-ev.json
```

- [ ] 409 with missing evidence / closure reason when gates on

### B4 — Manual audit (WFMApp)

**UI:** `http://localhost:3000/manual-audit`

```bash
curl -s "$WFM_URL/audit/manual-queue?tenant_id=default" \
  -H "Authorization: Bearer $TOKEN" | python3 -m json.tool

curl -s -X POST "$WFM_URL/audit/manual-queue/$TASK_ID/decide" \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"decision":"approved","reason":"E2E photos acceptable","actor":"auditor@wfm.com"}' \
  | python3 -m json.tool
```

Then **complete again** with the same evidence payload (AI skipped after approve).

**Pass**
- [ ] `approved` → can complete; `rejected` → stays blocked; `retake_requested` → re-runs AI on next complete

### B5 — Inventory sync failure + retry (optional)

```bash
curl -s -X POST "$WFM_URL/task-instances/$TASK_ID/inventory-sync/retry?tenant_id=default" \
  -H "Authorization: Bearer $TOKEN" | python3 -m json.tool
```

**Pass**
- [ ] Failed sync → `exception` + `inventory_sync_exception`; retry clears or scheduled job retries

### B6 — Closure gates

With `WFM_CLOSURE_ENABLED=true`, inspect holds after a blocked complete:

```bash
curl -s "$WFM_URL/task-instances/$TASK_ID" -H "Authorization: Bearer $TOKEN" \
  | python3 -c "
import sys,json
t=json.load(sys.stdin)
print(t.get('status'), t.get('operational_phase'), t.get('error_message'))
print((t.get('output_data') or {}).get('closure_hold'))
"
```

**Pass**
- [ ] Blocked complete → `operational_phase=exception`, `closure_hold.reason_codes` set
- [ ] After fixing gates (approve audit, reconcile assets, sync inventory), complete succeeds
- [ ] Sibling tasks: order does not close until all terminal (`completed` / `cancelled` / `waived`)

### B7 — CRM enrichment on close

```bash
curl -s "$CRM_URL/__admin/requests" | python3 -c "
import sys,json
reqs=json.load(sys.stdin).get('requests',[])
cbs=[r for r in reqs if 'workOrderStatusCallback' in (r.get('request') or {}).get('url','')]
print('callbacks', len(cbs))
body=(cbs[-1].get('request') or {}).get('body','') if cbs else ''
print(body[:1200])
"
```

**Pass**
- [ ] Final `state=completed` (TMF)
- [ ] `extensions` includes some of: `completionSummary`, `evidenceAudit`, `manualAudit`, `inventorySync`, `reservationIds`, `documentRefs`, `operationalPhase`, `vendor`
- [ ] No non-TMF values in `state`

---

## 6. End-to-end checklist (print / ticket)

### Track A
- [ ] Step 1 CRM create
- [ ] Step 2 FSM WO + create callback
- [ ] Step 3 tasks sequenced
- [ ] Step 4 assigned
- [ ] Step 5 dispatcher UI (optional)
- [ ] Step 6 tech visibility
- [ ] Step 7 traveling → arrived → in_progress → complete
- [ ] Step 8 CRM `inProgress` then `completed`

### Track B (additive)
- [ ] Inventory search + reserve → `assets_reserved` + CRM milestone
- [ ] Custody collected/installed
- [ ] Structured evidence complete
- [ ] AI audit PASS **or** manual approve path
- [ ] Inventory consume/return synced
- [ ] Closure gates block then allow
- [ ] Enriched CRM callback on complete

### Traceability
- [ ] Same `$CORRELATION_ID` on inbound create and outbound callbacks when available
- [ ] `GET /integration/crm/events` shows inbound + outbound for the CRM order

---

## 7. UI surface map

| Surface | URL | Flow step |
|---------|-----|-----------|
| Orders / dispatch | `http://localhost:3000/orders/...` | 3–5 |
| Manual audit | `http://localhost:3000/manual-audit` | B4 |
| Inventory | `http://localhost:3000/operations/inventory` | B1 / B5 |
| WFMMobile task detail | Expo | 6–7 |
| Mock CRM admin | `http://localhost:9090/__admin` | 1, 8 |

---

## 8. Troubleshooting

| Symptom | Likely cause | Fix |
|---------|--------------|-----|
| No FSM order after CRM create | Webhook not fired | Fallback `POST /integration/crm/orders`; check WireMock mappings |
| Complete 409 evidence | Validation on | Send full `output_data.evidence` |
| Complete 409 manual_audit | AI non-PASS | Approve on `/manual-audit` |
| Complete 409 inventory | Sync failed | `.../inventory-sync/retry`; check provider stub/uim |
| Complete 409 closure | Closure gates | Inspect `closure_hold.reason_codes`; enable/reconcile gates |
| No CRM callbacks | URL/enabled off | `CRM_CALLBACK_URL`, `CRM_CALLBACK_ENABLED=true` |
| Reserve 409 noop | Inventory off | `WFM_INVENTORY_PROVIDER=stub` |
| Empty tech list | Seed missing | Re-run `./scripts/seed-postgres.sh` |

Backend log: `tail -f .dev-logs/wfmbackend.log` (when started via `dev-up`).

---

## 9. Automated / scripted shortcuts

| Script / doc | Covers |
|--------------|--------|
| `./scripts/crm-tmf697-demo.sh` | Thin CRM → assign → complete → sync |
| [crm-tmf697-functionality-test.md](crm-tmf697-functionality-test.md) | Payload-level CRM POC checklist |
| This document | Full flow diagram + FSM gates |

Prefer this guide when validating **`feature/fsm-e2e-sequence-gaps`** (PR1–PR14) against the business flow diagram.

---

## 10. Sign-off template

| Field | Value |
|-------|-------|
| Date | |
| Build / commit | `git rev-parse --short HEAD` on integration branch |
| Track | A / B |
| Tester | |
| Result | Pass / Fail |
| Notes / defects | |
