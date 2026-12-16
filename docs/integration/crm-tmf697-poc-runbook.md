# CRM → TMF697 → FSM POC Runbook

## Prerequisites

- Docker Desktop (Postgres + optional WireMock)
- Java 25, Node 20+
- WFMBackend on `:8080`

## Quick start

```bash
# Terminal 1 — database + backend
./scripts/dev-up-postgres.sh
./scripts/seed-postgres.sh
./scripts/dev-run-backend.sh

# Terminal 2 — mock CRM (WireMock on :9090)
docker compose --profile mocks up -d mock-gateway

# Terminal 3 — run POC
chmod +x scripts/crm-tmf697-demo.sh
./scripts/crm-tmf697-demo.sh
```

## Checklist mapping

| Item | How to verify |
|------|----------------|
| CRM order created | Demo script POSTs to `POST /crm/api/v1/customerOrders` |
| TMF697 triggered | WireMock auto-webhooks `POST /integration/crm/orders` (or script fallback) |
| FSM work order created | `GET /orders/{crmOrderId}` or TMF697 `GET /workOrder/{id}` |
| Work order ID captured | `workOrderCreateEvent` in `GET /integration/crm/events` and WireMock `__admin/requests` |
| Status sync | `GET /crm/api/v1/customerOrders/{id}` via WireMock proxy shows live `syncStatus` |
| Error handling | POST TMF697 without `workOrderItem` → 409; unknown product → 400 |
| Demo ready | `scripts/crm-tmf697-demo.sh` exits 0 |

## API surfaces

| Endpoint | Purpose |
|----------|---------|
| `POST /crm/api/v1/customerOrders` | Mock CRM (WireMock) |
| `POST /integration/crm/orders` | CRM order-created webhook → auto TMF697 create |
| `POST /tmf-api/workOrderManagement/v4/workOrder` | TMF697 direct create |
| `POST /crm/api/v1/workOrderStatusCallback` | Mock CRM status receiver (validates eventType) |
| `GET /crm/api/v1/customerOrders/{id}` | Proxies to FSM `GET /integration/crm/orders/{id}` |
| `GET /integration/crm/orders/{id}` | FSM sync read model (debug + WireMock proxy target) |

## Real CRM integration (seamless swap)

1. **Inbound:** CRM POSTs `orderCreated` to `https://<wfm-host>/integration/crm/orders`  
   or calls TMF697 `POST /tmf-api/workOrderManagement/v4/workOrder` directly.

2. **Outbound:** Point env vars at the real CRM — no FSM code changes:

```bash
export CRM_CALLBACK_URL=https://crm.example.com/api/v1/workOrderStatusCallback
export CRM_CALLBACK_API_KEY=your-secret
export INTEGRATION_API_KEY=your-inbound-key   # optional
```

3. **CRM implements the callback contract** (`workOrderCreateEvent`, `workOrderStateChangeEvent`) — see sample JSON below.
   Outbound `workOrder` may include an `extensions` object (when `CRM_CALLBACK_ENRICHMENT_ENABLED=true`):
   `operationalPhase`, `completionSummary`, `closureCode` / `closureHold`, `evidenceAudit`, `manualAudit`,
   `inventorySync`, `reservationIds`, `documentRefs`, `vendor` (`generic` or `siebel` alias).
   TMF `state` remains the coarse vocabulary only — do not invent non-TMF CRM states.

4. **CRM read API:** Real CRM stores callback payloads and exposes `GET /customerOrders/{id}` with `fsmWorkOrderId` and `syncStatus`. Remove WireMock in production.

5. **FSM debug endpoint:** `GET /integration/crm/orders/{crmOrderId}` mirrors what WireMock proxies during local POC.

6. **Env (optional):** `CRM_VENDOR=generic|siebel`, `CRM_CALLBACK_ENRICHMENT_ENABLED=true|false`.

## Record a captioned demo video (no voice)

Share the full flow with your team — captions only, no narration:

```bash
chmod +x scripts/record-crm-tmf697-demo.sh
./scripts/record-crm-tmf697-demo.sh
```

Output: `docs/recordings/crm-tmf697-demo/crm-tmf697-demo.mp4`

Segments covered:
1. CRM order created (mock CRM)
2. TMF697 / FSM work order + tasks
3. WFMApp dispatch console (order detail)
4. Auto-assigned technician
5. Task completion → status update
6. Mock CRM sync status + callbacks
7. Summary checklist

Sample payloads for the **single CRM → TMF697 → FSM requirement**:

- [`crm-tmf697-broadband-poc-sample.json`](crm-tmf697-broadband-poc-sample.json) — CRM order + equivalent TMF697 work order + callbacks (one flow)
- [`tmf697-broadband-install-sample.json`](tmf697-broadband-install-sample.json) — TMF697 body only (direct API use)
