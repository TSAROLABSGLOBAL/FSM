# CRM → TMF621 Trouble Ticket → TMF697 → FSM POC Runbook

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
chmod +x scripts/crm-tmf621-demo.sh
./scripts/crm-tmf621-demo.sh

# Optional: exercise other ticket types
TICKET_TYPE=OntCpeFailure ./scripts/crm-tmf621-demo.sh
TICKET_TYPE=LineFiberFault ./scripts/crm-tmf621-demo.sh
```

## Checklist mapping

| Item | How to verify |
|------|----------------|
| Trouble Ticket created | Demo script POSTs to `POST /crm/api/v1/troubleTickets` |
| TMF621 flow validated | `GET /tmf-api/troubleTicket/v4/troubleTicket/{id}` |
| TMF697 API triggered | `GET /tmf-api/workOrderManagement/v4/workOrder/{id}` |
| Work Order created in FSM | `GET /orders/{crmTicketId}` or sync read model |
| Ticket ↔ Work Order linked | `crm_trouble_ticket_links` via `GET /integration/crm/troubleTickets/{id}` |
| Technician updates working | Task complete in demo step 5 |
| Status sync completed | WireMock sees WO + trouble-ticket callbacks |
| Error scenarios tested | POST TMF621 without `description` / unknown `ticketType` → 409 |
| Demo ready | `scripts/crm-tmf621-demo.sh` exits 0 |

## Supported ticket types

| `ticketType` | Field work |
|--------------|------------|
| `BroadbandOutage` | Diagnose/restore broadband outage |
| `OntCpeFailure` | Replace/repair ONT or CPE |
| `LineFiberFault` | Locate/repair line or fiber fault |

## API surfaces

| Endpoint | Purpose |
|----------|---------|
| `POST /crm/api/v1/troubleTickets` | Mock CRM create (WireMock webhook) |
| `POST /integration/crm/troubleTickets` | CRM ticket-created webhook → TMF621 → TMF697 |
| `POST /tmf-api/troubleTicket/v4/troubleTicket` | TMF621 direct create |
| `GET /tmf-api/troubleTicket/v4/troubleTicket/{id}` | Retrieve ticket (includes related work order) |
| `POST /tmf-api/workOrderManagement/v4/workOrder` | TMF697 (triggered internally) |
| `POST /crm/api/v1/workOrderStatusCallback` | Mock CRM WO callbacks |
| `POST /crm/api/v1/troubleTicketStatusCallback` | Mock CRM ticket callbacks |
| `GET /crm/api/v1/troubleTickets/{id}` | Proxies FSM sync read model |
| `GET /integration/crm/troubleTickets/{id}` | FSM sync read model |

## Real CRM integration (seamless swap)

1. **Inbound:** CRM POSTs `troubleTicketCreated` to `https://<wfm-host>/integration/crm/troubleTickets`  
   or calls TMF621 `POST /tmf-api/troubleTicket/v4/troubleTicket` directly.

2. **Outbound:** Point env vars at the real CRM — no FSM code changes:

```bash
export CRM_CALLBACK_URL=https://crm.example.com/api/v1/workOrderStatusCallback
export CRM_TROUBLE_TICKET_CALLBACK_URL=https://crm.example.com/api/v1/troubleTicketStatusCallback
export CRM_CALLBACK_API_KEY=your-secret
export INTEGRATION_API_KEY=your-inbound-key   # optional
```

3. **CRM implements both callback contracts:**
   - `workOrderCreateEvent` / `workOrderStateChangeEvent`
   - `troubleTicketCreateEvent` / `troubleTicketStateChangeEvent`

## Samples

- [`crm-tmf621-trouble-ticket-poc-sample.json`](crm-tmf621-trouble-ticket-poc-sample.json)
- Postman: `WFMBackend/postman/WFM-TMF621-TroubleTicket-POC.postman_collection.json`
