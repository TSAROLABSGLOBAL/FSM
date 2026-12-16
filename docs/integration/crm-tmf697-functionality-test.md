# CRM → TMF697 → FSM Functionality Test Guide

Manual test checklist matching the payloads and flow shown in
[`docs/recordings/crm-tmf697-demo/crm-tmf697-demo.mp4`](../recordings/crm-tmf697-demo/crm-tmf697-demo.mp4).

For the **full business flow diagram** (Steps 1–8) plus assets / evidence / audit / inventory / closure / enriched CRM callbacks, use **[`fsm-e2e-functionality-test.md`](fsm-e2e-functionality-test.md)** instead.

**Flow under test:** CRM order → TMF697 webhook → FSM work order → assignment → task complete → CRM status sync

| Base URL | Default |
|----------|---------|
| Mock CRM (WireMock) | `http://localhost:9090` |
| WFMBackend (FSM) | `http://localhost:8080` |
| WFMApp (optional UI check) | `http://localhost:3000` |

---

## Prerequisites

```bash
./scripts/dev-up-postgres.sh
./scripts/seed-postgres.sh
./scripts/dev-run-backend.sh

# separate terminal — mock CRM
docker compose --profile mocks up -d mock-gateway
```

Health checks:

```bash
curl -sf http://localhost:8080/actuator/health
curl -sf http://localhost:9090/__admin/health
```

Use a unique CRM order ID per run (demo used `CRM-ORD-REC-*`):

```bash
export CRM_ORDER_ID="CRM-ORD-TEST-$(date +%s)"
export CORRELATION_ID="corr-${CRM_ORDER_ID}"
export CRM_URL=http://localhost:9090
export WFM_URL=http://localhost:8080
```

---

## Step 1 — Create CRM broadband installation order

**Demo caption:** *A broadband installation order is created in the mock CRM.*

**Endpoint:** `POST /crm/api/v1/customerOrders`

**Payload** (same fields as the demo recording):

```json
{
  "crmOrderId": "CRM-ORD-TEST-REPLACE",
  "product": "BroadbandInstallation",
  "customerName": "Jane Doe",
  "customerId": "CUST-DEMO-001",
  "address": "233 S Wacker Dr, Chicago",
  "latitude": 41.878876,
  "longitude": -87.635915,
  "priority": "2",
  "correlationId": "corr-CRM-ORD-TEST-REPLACE"
}
```

**curl:**

```bash
curl -s -X POST "$CRM_URL/crm/api/v1/customerOrders" \
  -H 'Content-Type: application/json' \
  -d "{
    \"crmOrderId\": \"$CRM_ORDER_ID\",
    \"product\": \"BroadbandInstallation\",
    \"customerName\": \"Jane Doe\",
    \"customerId\": \"CUST-DEMO-001\",
    \"address\": \"233 S Wacker Dr, Chicago\",
    \"latitude\": 41.878876,
    \"longitude\": -87.635915,
    \"priority\": \"2\",
    \"correlationId\": \"$CORRELATION_ID\"
  }" | python3 -m json.tool
```

**Expect:** HTTP 200/201 with the CRM order echoed (or accepted). WireMock auto-webhooks FSM after create.

**Pass criteria:**
- [ ] CRM accepts the order
- [ ] Response includes `crmOrderId` matching the request

Wait a few seconds for the async webhook:

```bash
sleep 3
```

---

## Step 2 — CRM webhook → TMF697 / FSM work order

**Demo caption:** *CRM webhook triggers TMF697 — FSM creates the work order and field tasks.*

WireMock posts an `orderCreated` event to FSM. Equivalent payload (used as fallback if webhook did not fire):

**Endpoint:** `POST /integration/crm/orders`

```json
{
  "eventType": "orderCreated",
  "crmOrderId": "CRM-ORD-TEST-REPLACE",
  "product": "BroadbandInstallation",
  "customerName": "Jane Doe",
  "customerId": "CUST-DEMO-001",
  "address": "233 S Wacker Dr, Chicago",
  "latitude": 41.878876,
  "longitude": -87.635915,
  "priority": "2",
  "correlationId": "corr-CRM-ORD-TEST-REPLACE"
}
```

**Fallback curl** (only if Step 3 lookup fails):

```bash
curl -s -X POST "$WFM_URL/integration/crm/orders" \
  -H 'Content-Type: application/json' \
  -H "X-Correlation-Id: $CORRELATION_ID" \
  -d "{
    \"eventType\": \"orderCreated\",
    \"crmOrderId\": \"$CRM_ORDER_ID\",
    \"product\": \"BroadbandInstallation\",
    \"customerName\": \"Jane Doe\",
    \"customerId\": \"CUST-DEMO-001\",
    \"address\": \"233 S Wacker Dr, Chicago\",
    \"latitude\": 41.878876,
    \"longitude\": -87.635915,
    \"priority\": \"2\",
    \"correlationId\": \"$CORRELATION_ID\"
  }" | python3 -m json.tool
```

### Equivalent TMF697 body (direct create, optional)

If calling TMF697 instead of the CRM webhook:

**Endpoint:** `POST /tmf-api/workOrderManagement/v4/workOrder`

```json
{
  "description": "FTTH broadband installation",
  "externalId": "CRM-ORD-TEST-REPLACE",
  "priority": "2",
  "requestedCompletionDate": "2026-07-15T12:00:00Z",
  "workOrderItem": [
    {
      "id": "1",
      "action": "add",
      "work": {
        "description": "Install ONT and activate fiber",
        "workSpecification": {
          "id": "bb-install-001",
          "name": "BroadbandInstallation"
        },
        "place": [
          {
            "role": "InstallationPlace",
            "name": "233 S Wacker Dr, Chicago",
            "geographicLocation": {
              "latitude": 41.878876,
              "longitude": -87.635915
            }
          }
        ],
        "relatedParty": [
          {
            "id": "CUST-DEMO-001",
            "name": "Jane Doe",
            "role": "Customer"
          }
        ]
      }
    }
  ]
}
```

```bash
curl -s -X POST "$WFM_URL/tmf-api/workOrderManagement/v4/workOrder" \
  -H 'Content-Type: application/json' \
  -d @docs/integration/tmf697-broadband-install-sample.json | python3 -m json.tool
```

*(Replace `externalId` in the sample file with your `$CRM_ORDER_ID` when testing.)*

**Pass criteria:**
- [ ] FSM creates a work order with `external_id` / `externalId` = CRM order ID
- [ ] BroadbandInstallation process/tasks are created

---

## Step 3 — Verify FSM work order (dispatch console)

**Demo caption:** *The work order appears in the FSM dispatch console with linked CRM ID.*

Lookup by CRM external ID:

```bash
curl -s "$WFM_URL/orders/$CRM_ORDER_ID" | python3 -m json.tool
```

Capture FSM work order ID:

```bash
export WORK_ORDER_ID=$(curl -s "$WFM_URL/orders/$CRM_ORDER_ID" \
  | python3 -c "import sys,json; print(json.load(sys.stdin).get('id',''))")
echo "FSM Work Order ID: $WORK_ORDER_ID"
```

TMF697 resource:

```bash
curl -s "$WFM_URL/tmf-api/workOrderManagement/v4/workOrder/$WORK_ORDER_ID" | python3 -m json.tool
```

Order details (tasks):

```bash
curl -s "$WFM_URL/orders/$WORK_ORDER_ID/details" | python3 -m json.tool
```

**UI check (optional):** open `http://localhost:3000/orders/$WORK_ORDER_ID` and confirm CRM ID is linked.

**Pass criteria:**
- [ ] `GET /orders/{crmOrderId}` returns the order
- [ ] TMF697 GET returns the same work order
- [ ] Tasks exist for broadband install

---

## Step 4 — Auto-assignment

**Demo caption:** *Tasks are auto-assigned to the nearest skilled technician.*

```bash
curl -s "$WFM_URL/orders/$WORK_ORDER_ID/details" \
  | python3 -c "
import sys, json
d = json.load(sys.stdin)
for pi in d.get('process_instances', []):
  for t in pi.get('tasks', []):
    print(t.get('id') or t.get('_id'), t.get('status'), t.get('assigned_to') or t.get('technician_id') or t.get('assignee'))
"
```

**Pass criteria:**
- [ ] At least one task has an assignee / technician
- [ ] (UI) Dispatch console shows assignment on the order page

---

## Step 5 — Complete field tasks (status update)

**Demo caption:** *Technician completes installation — FSM updates order status.*

**Auth:**

```bash
export TOKEN=$(curl -s -X POST "$WFM_URL/auth/login" \
  -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"Admin@2026!"}' \
  | python3 -c "import sys,json; d=json.load(sys.stdin); print(d.get('access_token') or d.get('token',''))")
```

**Complete first incomplete task** — payload from the demo:

```json
{
  "output_data": {
    "result": "installed"
  },
  "notes": "Demo complete"
}
```

```bash
export TASK_ID=$(curl -s "$WFM_URL/orders/$WORK_ORDER_ID/details" \
  | python3 -c "
import sys,json
d=json.load(sys.stdin)
for pi in d.get('process_instances',[]):
  for t in pi.get('tasks',[]):
    if t.get('status')!='completed':
      print(t.get('id') or t.get('_id')); raise SystemExit
")

curl -s -X POST "$WFM_URL/task-instances/$TASK_ID/complete" \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"output_data":{"result":"installed"},"notes":"Demo complete"}' | python3 -m json.tool
```

To mirror the full recording (all tasks):

```bash
# loop remaining incomplete tasks with the same complete payload
```

**Pass criteria:**
- [ ] Task status becomes `completed`
- [ ] Order / process status advances

```bash
sleep 2
```

---

## Step 6 — CRM status callbacks and sync

**Demo caption:** *FSM sends status callbacks — mock CRM shows synced work order ID and status.*

### Expected callback payloads

**Endpoint (CRM):** `POST /crm/api/v1/workOrderStatusCallback`

**workOrderCreateEvent:**

```json
{
  "eventType": "workOrderCreateEvent",
  "event": {
    "workOrder": {
      "id": "{fsm-order-id}",
      "href": "/tmf-api/workOrderManagement/v4/workOrder/{fsm-order-id}",
      "externalId": "CRM-ORD-TEST-REPLACE",
      "state": "acknowledged"
    }
  }
}
```

**workOrderStateChangeEvent:**

```json
{
  "eventType": "workOrderStateChangeEvent",
  "correlationId": "{correlation-id}",
  "event": {
    "workOrder": {
      "id": "{fsm-order-id}",
      "href": "/tmf-api/workOrderManagement/v4/workOrder/{fsm-order-id}",
      "externalId": "CRM-ORD-TEST-REPLACE",
      "state": "completed",
      "crmOrderId": "CRM-ORD-TEST-REPLACE",
      "extensions": {
        "vendor": "generic",
        "operationalPhase": "completed",
        "completionSummary": "Install: Done on site",
        "evidenceAudit": { "decision": "PASS" },
        "inventorySync": { "status": "synced" },
        "reservationIds": [{ "id": "...", "reservationNumber": "WFM-...", "status": "consumed" }],
        "documentRefs": [{ "id": "...", "filename": "photo.jpg", "documentType": "photo" }]
      }
    }
  }
}
```

`state` is always a TMF697 value. Mid-lifecycle milestones (e.g. `assets_reserved`, `manual_audit_pending`) also emit `workOrderStateChangeEvent` with mapped coarse `state` and `extensions.operationalPhase`.
### Assert WireMock received callbacks

```bash
curl -s "$CRM_URL/__admin/requests" \
  | python3 -c "
import sys,json
reqs=json.load(sys.stdin).get('requests',[])
cbs=[r for r in reqs if '/crm/api/v1/workOrderStatusCallback' in (r.get('request') or {}).get('url','')]
print('callback_count=', len(cbs))
for r in cbs[-3:]:
  print(r.get('request',{}).get('body','')[:500])
"
```

### CRM sync read model

```bash
curl -s "$CRM_URL/crm/api/v1/customerOrders/$CRM_ORDER_ID" | python3 -m json.tool
```

Or directly on FSM:

```bash
curl -s "$WFM_URL/integration/crm/orders/$CRM_ORDER_ID" | python3 -m json.tool
curl -s "$WFM_URL/integration/crm/events?crmOrderId=$CRM_ORDER_ID" | python3 -m json.tool
```

**Pass criteria:**
- [ ] At least one `workOrderStatusCallback` recorded in WireMock
- [ ] Sync response includes `fsmWorkOrderId` / work order id and a non-empty `syncStatus`
- [ ] Audit events include outbound `workOrderCreateEvent` (and state change after complete)

---

## Error cases

| Case | Request | Expect |
|------|---------|--------|
| TMF697 without `workOrderItem` | `POST /tmf-api/workOrderManagement/v4/workOrder` with empty/missing items | `409` |
| Unknown product | CRM/webhook with unsupported `product` | `400` |

Example invalid TMF697 body:

```bash
curl -s -o /tmp/tmf-err.json -w "%{http_code}\n" -X POST \
  "$WFM_URL/tmf-api/workOrderManagement/v4/workOrder" \
  -H 'Content-Type: application/json' \
  -d '{"description":"bad","externalId":"CRM-BAD-1","priority":"2"}'
# expect 409
cat /tmp/tmf-err.json | python3 -m json.tool
```

---

## One-shot automation

Same flow as this guide and the demo video:

```bash
chmod +x scripts/crm-tmf697-demo.sh
./scripts/crm-tmf697-demo.sh
```

---

## Final checklist (demo summary)

- [ ] CRM order created (`POST /crm/api/v1/customerOrders`)
- [ ] TMF697 / integration webhook triggered
- [ ] FSM work order created and linked via CRM `externalId`
- [ ] Work order ID captured (`workOrderCreateEvent`)
- [ ] Tasks auto-assigned
- [ ] Task completion sent (`output_data.result = installed`)
- [ ] Status sync callbacks received by CRM
- [ ] `GET .../customerOrders/{id}` shows synced status

**Sample payload reference:** [`crm-tmf697-broadband-poc-sample.json`](crm-tmf697-broadband-poc-sample.json)  
**Runbook:** [`crm-tmf697-poc-runbook.md`](crm-tmf697-poc-runbook.md)
