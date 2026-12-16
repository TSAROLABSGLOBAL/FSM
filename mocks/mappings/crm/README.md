# Mock CRM stubs (WireMock)

Simulates an external CRM for the CRM → TMF697 / TMF646 / TMF621 → FSM POCs.

## Architecture

```
FSM (WFMBackend)
  ├─ POST CRM_CALLBACK_URL                      →  WireMock workOrderStatusCallback
  ├─ POST CRM_APPOINTMENT_CALLBACK_URL          →  WireMock appointmentStatusCallback
  ├─ POST CRM_TROUBLE_TICKET_CALLBACK_URL       →  WireMock troubleTicketStatusCallback
  └─ GET  /integration/crm/orders|appointments|troubleTickets/{id}  ←  sync read models

WireMock GET /crm/api/v1/customerOrders|appointments|troubleTickets/{id}
  └─ proxies to FSM integration sync endpoints (POC convenience)
```

## Stubs

| Endpoint | Behavior |
|----------|----------|
| `POST /crm/api/v1/customerOrders` | Creates order; auto-webhooks FSM `/integration/crm/orders` |
| `POST /crm/api/v1/appointments` | Books appointment; auto-webhooks FSM `/integration/crm/appointments` |
| `POST /crm/api/v1/troubleTickets` | Creates trouble ticket; auto-webhooks FSM `/integration/crm/troubleTickets` |
| `POST /crm/api/v1/workOrderStatusCallback` | Accepts work-order create/state events (204) |
| `POST /crm/api/v1/appointmentStatusCallback` | Accepts appointment create/state events (204) |
| `POST /crm/api/v1/troubleTicketStatusCallback` | Accepts trouble-ticket create/state events (204) |
| `GET /crm/api/v1/customerOrders/{id}` | Proxies to FSM order sync read model |
| `GET /crm/api/v1/appointments/{id}` | Proxies to FSM appointment sync read model |
| `GET /crm/api/v1/troubleTickets/{id}` | Proxies to FSM trouble-ticket sync read model |

## Start

```bash
docker compose --profile mocks up -d mock-gateway
./scripts/crm-tmf697-demo.sh      # work-order POC
./scripts/crm-tmf646-demo.sh      # appointment POC
./scripts/crm-tmf621-demo.sh      # trouble-ticket POC
```

WireMock: **http://localhost:9090**  
WFMBackend must be on **http://localhost:8080** (WireMock webhooks and GET proxy use `host.docker.internal`).

Webhook templates must use `originalRequest` (not `request`) when reading the inbound CRM body — WireMock webhook templating only exposes the trigger as `originalRequest`.

## Real CRM integration (seamless swap)

1. **Inbound (CRM → FSM):** CRM posts `orderCreated` to `POST /integration/crm/orders`,  
   `appointmentBooked` to `POST /integration/crm/appointments`,  
   and/or `troubleTicketCreated` to `POST /integration/crm/troubleTickets`  
   _or_ calls TMF697 / TMF646 / TMF621 APIs directly.

2. **Outbound (FSM → CRM):** Set env vars — no code changes:

```bash
export CRM_CALLBACK_URL=https://crm.example.com/api/v1/workOrderStatusCallback
export CRM_APPOINTMENT_CALLBACK_URL=https://crm.example.com/api/v1/appointmentStatusCallback
export CRM_TROUBLE_TICKET_CALLBACK_URL=https://crm.example.com/api/v1/troubleTicketStatusCallback
export CRM_CALLBACK_API_KEY=your-secret
export CRM_CALLBACK_ENABLED=true
```

3. **CRM callback contract:**

- `workOrderCreateEvent` / `workOrderStateChangeEvent`
- `appointmentCreateEvent` / `appointmentStateChangeEvent`
- `troubleTicketCreateEvent` / `troubleTicketStateChangeEvent`

Sample payloads:
- [`docs/integration/crm-tmf697-broadband-poc-sample.json`](../../docs/integration/crm-tmf697-broadband-poc-sample.json)
- [`docs/integration/crm-tmf646-appointment-poc-sample.json`](../../docs/integration/crm-tmf646-appointment-poc-sample.json)
- [`docs/integration/crm-tmf621-trouble-ticket-poc-sample.json`](../../docs/integration/crm-tmf621-trouble-ticket-poc-sample.json)
