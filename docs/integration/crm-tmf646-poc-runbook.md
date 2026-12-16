# CRM → TMF646 Appointment Booking → FSM POC Runbook

## Prerequisites

- Docker Desktop (Postgres + WireMock)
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
chmod +x scripts/crm-tmf646-demo.sh
./scripts/crm-tmf646-demo.sh
```

## Checklist mapping

| Item | How to verify |
|------|----------------|
| Slots fetched successfully | Demo step 1: `POST /tmf-api/appointment/v4/searchTimeSlot` returns `availableTimeSlot` |
| TMF646 API working | Create/get/patch/delete appointment under `/tmf-api/appointment/v4` |
| Appointment booked | CRM `POST /crm/api/v1/appointments` → FSM webhook → TMF appointment |
| Appointment ID captured | `GET /integration/crm/appointments/{crmOrderId}` and TMF `GET /appointment/{id}` |
| Technician auto-assign | Appointment `status=confirmed` + `calendarEvent.id` (disable with `auto_assign=false`) |
| Calendar sync validated | Technician calendar entry + `GET /api/v1/appointments?states=SCHEDULED` + CRM callback |
| No overlap in booking | Same technician/slot rejected with `409` when unavailable |
| Error scenarios tested | Missing `validFor` → `400`; unknown id → `404`; invalid transition → `409` |
| Demo ready | `scripts/crm-tmf646-demo.sh` exits 0 |

## API surfaces

| Endpoint | Purpose |
|----------|---------|
| `POST /tmf-api/appointment/v4/searchTimeSlot` | Find available slots (reuses scheduling availability) |
| `POST /tmf-api/appointment/v4/appointment?auto_assign=true` | Book appointment (+ work order) |
| `GET/PATCH/DELETE /tmf-api/appointment/v4/appointment/{id}` | Retrieve / update / cancel |
| `POST/GET/DELETE /tmf-api/appointment/v4/hub` | Event subscription hub (POC) |
| `POST /crm/api/v1/appointments` | Mock CRM book (WireMock webhook to FSM) |
| `POST /integration/crm/appointments` | CRM → FSM appointment webhook |
| `GET /integration/crm/appointments/{crmOrderId}` | Sync read model |
| `POST /crm/api/v1/appointmentStatusCallback` | Mock CRM appointment callbacks |

## Auto-assign

- Default: `auto_assign=true` on TMF create and CRM webhook
- Disable: `?auto_assign=false` — appointment stays `initialized` / `PENDING` until confirmed later

## Real CRM swap

```bash
export CRM_APPOINTMENT_CALLBACK_URL=https://crm.example.com/api/v1/appointmentStatusCallback
export CRM_CALLBACK_API_KEY=your-secret
export INTEGRATION_API_KEY=your-inbound-key   # optional
```

Inbound: CRM posts to `POST /integration/crm/appointments` or calls TMF646 directly.

## Samples

- [`crm-tmf646-appointment-poc-sample.json`](crm-tmf646-appointment-poc-sample.json)
- Postman: `WFMBackend/postman/WFM-TMF646-Appointment-POC.postman_collection.json`
