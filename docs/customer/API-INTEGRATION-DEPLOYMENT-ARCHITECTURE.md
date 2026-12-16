# API, Integration & Deployment Architecture

**Audience:** Integration architects, solution engineers, IT operations  
**Version:** 1.0 · August 2026  
**Scope:** wfmIntegrated field-service platform — work orders, BPMN orchestration, dispatch, field execution, CRM sync

---

## 1. System context

The platform is a **mono-repo** with one backend API, one PostgreSQL database, and two client applications. External systems connect via REST (TMF Open APIs, simplified CRM webhooks, or legacy XML/OSM ingest).

```mermaid
flowchart LR
  subgraph external["External systems"]
    CRM[CRM / OSS / BSS]
    UIM[Resource inventory]
    Planner[Network planner]
  end

  subgraph platform["wfmIntegrated"]
    App[WFMApp — admin UI]
    Mobile[WFMMobile — field app]
    API[WFMBackend — REST :8080]
    DB[(PostgreSQL)]
  end

  subgraph optional["Optional services"]
    BPMN[Spiff BPMN :8100]
    Paperless[Paperless-ngx :8020]
    Push[Expo Push API]
  end

  CRM -->|TMF / webhooks| API
  UIM -->|HTTP| API
  Planner -->|callback| API
  App -->|HTTPS / BFF| API
  Mobile -->|JWT REST| API
  API --> DB
  API -.-> BPMN
  API -.-> Paperless
  API -.-> Push
  API -->|status callbacks| CRM
```

| Component | Technology | Role | Default port |
|-----------|------------|------|--------------|
| **WFMBackend** | Java 25, Spring Boot 3.5 | All REST APIs, auth, integrations, BPMN adapter | 8080 |
| **WFMApp** | Next.js 15 | Dispatcher / admin UI, BFF proxy | 3000 |
| **WFMMobile** | Expo SDK 54 | Technician field app | Expo dev server |
| **PostgreSQL** | 16 + PostGIS | Operational datastore (Flyway migrations) | 5432 |

Legacy service names in the admin UI proxy (`order`, `process`, `vendor`, etc.) all resolve to the same backend on `:8080`.

---

## 2. Deployment topology

### Reference layout

```mermaid
flowchart TB
  subgraph edge["Edge"]
    LB[Load balancer / API gateway]
  end

  subgraph app["Application tier"]
    BE[WFMBackend — JAR or container]
    Web[WFMApp — Node or container]
  end

  subgraph data["Data tier"]
    PG[(PostgreSQL 16 + PostGIS)]
  end

  subgraph ext["External"]
    CRM[CRM / OSS]
    BPMN[Spiff BPMN]
  end

  Dispatchers --> Web
  Technicians --> BE
  CRM --> LB
  LB --> BE
  Web --> BE
  BE --> PG
  BE -.-> BPMN
  BE --> CRM
```

### Deployment options

| Mode | Components | Typical use |
|------|------------|-------------|
| **Local dev** | Docker Postgres + `./gradlew bootRun`; optional WireMock mocks on `:9090` | Developer workstation |
| **Docker Compose** | `postgres`, `wfmbackend` services from repo `docker-compose.yml` | Demo, CI, single-host |
| **Production** | Containerized backend behind LB; managed PostgreSQL; secrets via environment or vault | Live operations |

No Kubernetes or Terraform manifests are included in this repository. Production sizing and HA are deployment-specific.

### Health & observability

| Endpoint | Purpose |
|----------|---------|
| `GET /health` | Liveness |
| `GET /actuator/health` | Spring Actuator health |
| `GET /swagger-ui.html` | Interactive API explorer |
| `GET /v3/api-docs` | OpenAPI specification |
| `X-Correlation-Id` header | Request tracing (echoed in response) |

---

## 3. Integration map

### Inbound — external → platform

| Integration | Protocol | Entry point | Purpose |
|-------------|----------|-------------|---------|
| TMF697 Work Order | REST JSON | `POST /tmf-api/workOrderManagement/v4/workOrder` | Create/update work orders |
| TMF621 Trouble Ticket | REST JSON | `POST /tmf-api/troubleTicket/v4/troubleTicket` | Fault / repair requests |
| TMF646 Appointment | REST JSON | `POST /tmf-api/appointment/v4/appointment` | Appointment booking |
| CRM webhooks | REST JSON | `POST /integration/crm/orders`, `/troubleTickets`, `/appointments` | Simplified CRM payloads |
| Legacy ingest | XML / OSM | `POST /ingest/xml`, `POST /ingest/osm` | OSS/BSS order feed |
| Planner callback | REST JSON | `POST /integration/planner/plan-ready` | Plan-ready notification |

Inbound CRM calls accept optional `X-Correlation-Id`. Duplicate work orders are rejected using the external CRM ID (`external_id`).

### Outbound — platform → external

| Integration | Trigger | Config variable | Payload |
|-------------|---------|-----------------|---------|
| Work-order status callback | Task/process state change | `CRM_CALLBACK_URL` | TMF697-style status + extensions |
| Appointment callback | Appointment lifecycle | `CRM_APPOINTMENT_CALLBACK_URL` | TMF646 status |
| Trouble-ticket callback | Ticket lifecycle | `CRM_TROUBLE_TICKET_CALLBACK_URL` | TMF621 status |
| Planning notify | Task requires network plan | `WFM_PLANNING_NOTIFY_URL` | Work order / task context, site geo, **territory**, optional email recipients |
| Inventory sync | Reserve / install / return | `UIM_BASE_URL` | UIM physical device lifecycle |
| Push notification | Assignment / status change | `EXPO_PUSH_URL` | Mobile alert via Expo |

CRM callbacks are enabled by default (`CRM_CALLBACK_ENABLED=true`). Enrichment adds evidence, asset, closure metadata, and **WFM-resolved territory** when `CRM_CALLBACK_ENRICHMENT_ENABLED=true`.

### Territory resolution (CRM ↔ WFM region codes)

CRM systems typically send **address and/or lat/lng** — they do not need to know WFM internal territory codes upfront. WFM resolves site coordinates against its PostGIS hierarchy (`country → state → city → branch → area`) at order create/ingest and stores the result on `order.payload.territory`. That object is then published to CRM in callback extensions so the originating system can learn WFM region codes on the first milestone callback.

```json
"extensions": {
  "territory": {
    "countryCode": "US",
    "stateCode": "IL",
    "cityName": "Chicago",
    "branchCode": "CHI-SOUTH",
    "areaCode": "CHI-SW",
    "regionCode": "US-IL"
  }
}
```

`regionCode` is derived as `{countryCode}-{stateCode}` when both are present; otherwise it falls back to country only. Planners can use the same territory block (plus `regionCode`) in planning notify payloads to route emails or work queues without a global recipient list.

### Pluggable providers

Optional capabilities are selected via environment variables:

| Capability | Config key | Options | Default |
|------------|------------|---------|---------|
| BPMN engine | `BPMN_ENGINE_TYPE` | `embedded`, `spiff` | `spiff` |
| BPMN orchestration | `BPMN_ORCHESTRATION_MODE` | `blueprint`, `hybrid`, `full` | `hybrid` |
| Inventory | `WFM_INVENTORY_PROVIDER` | `noop`, `stub`, `uim` | `noop` |
| Planning | `WFM_PLANNING_PROVIDER` | `noop`, `http` | `noop` |
| Documents | `WFM_DOCUMENTS_PROVIDER` | `local`, `sharepoint` | `local` |
| Evidence AI audit | `WFM_EVIDENCE_AUDIT_ENABLED` | `local`, `http` | `false` |
| AI scheduling agent | `WFM_AI_ENABLED` | OpenAI via Spring AI | `false` |

---

## 4. API surface

Full API reference: `/swagger-ui.html` and `/v3/api-docs` on WFMBackend.

### Core domain

| Group | Base path | Key operations |
|-------|-----------|----------------|
| Auth | `/auth` | `POST /login`, `POST /verify` |
| Orders | `/orders` | List, create, get details, refresh progress |
| Process & tasks | `/process-instances`, `/task-instances`, `/processes/execute` | Start BPMN, assign, complete |
| Workforce | `/vendors`, `/technicians`, `/tasks/{id}/assign` | Search, auto-assign, manual override |
| Dispatch | `/api/v1/dispatch/*` | Dispatch board, map |
| Scheduling | `/api/v1/appointments` | Appointment CRUD |
| Notifications | `/api/v1/notifications` | In-app alerts, push token register |
| Territory | `/territories` | Geographic hierarchy |
| Tracking | `/technicians/{id}/tracking` | GPS location updates |

### Field execution & evidence

| Group | Base path | Key operations |
|-------|-----------|----------------|
| Task artifacts | `/api/v1/tasks/{id}/notes`, `/documents` | Notes, file upload |
| Vision / photos | `/api/v1/vision/*` | Photo slots, upload, validation |
| Manual audit | `/audit/manual-queue` | Approve, reject, request retake |
| Inventory | `/api/v1/inventory/*`, `/task-instances/{id}/assets/*` | Search, reserve, custody, sync |
| Planning docs | `/task-instances/{id}/planning-documents` | Attach approved planning files |
| Closure | *(on task complete)* | Policy gates evaluated before terminal state |

### BPMN & industry packs

| Group | Base path | Key operations |
|-------|-----------|----------------|
| Process definitions | `/bpmn/process-definitions` | List, upload BPMN XML |
| Industry packs | `/bpmn/industry-packs` | Pre-built vertical templates |
| Routing rules | `/process-routing-rules` | Map order type → process key |

### Admin UI proxy (WFMApp)

When `NEXT_PUBLIC_USE_BACKEND_PROXY=true`, the browser calls:

```
/api/backend/{service}/{path}
```

Next.js forwards to WFMBackend server-side. Use this in production to avoid exposing backend URLs and CORS issues.

---

## 5. End-to-end flow

```mermaid
sequenceDiagram
  participant CRM as CRM / OSS
  participant API as WFMBackend
  participant BPMN as BPMN engine
  participant Mobile as WFMMobile

  CRM->>API: POST /tmf-api/.../workOrder
  API->>API: Create order + start process
  API->>BPMN: startProcess (spiff mode)
  BPMN-->>API: User + service tasks
  API->>API: Auto-assign technician
  Mobile->>API: GET task queue (JWT)
  Mobile->>API: Upload evidence + complete task
  API->>CRM: Status callback (TMF697 + extensions)
```

**BPMN orchestration modes:**

| Mode | Behaviour |
|------|-----------|
| `blueprint` | Task list only; gates enforced in Java |
| `hybrid` | BPMN workers/gateways when the process opts in *(default)* |
| `full` | Always evaluate BPMN diagram gateways |

**BPMN engine modes:**

| `BPMN_ENGINE_TYPE` | Behaviour |
|--------------------|-----------|
| `spiff` | HTTP to Spiff at `BPMN_ENGINE_URL`; falls back to template tasks on failure |
| `embedded` | No external engine; predefined template tasks used |

---

## 6. Security

| Layer | Mechanism |
|-------|-----------|
| Session | Stateless JWT — `Authorization: Bearer` |
| Portal login | `POST /auth/login` → HS256 signed token |
| Inbound ingest | Optional `X-API-Key` header when `INTEGRATION_API_KEY` is set |
| Outbound CRM | Optional `CRM_CALLBACK_API_KEY` on callback requests |
| Multi-tenant | `tenant_id` query param / field on orders and APIs |
| Azure AD | WFMApp supports `AZURE_CLIENT_ID` / `AZURE_TENANT_ID` for portal SSO |

**Production requirements:**

- Replace default `JWT_SECRET_KEY` and all integration API keys.
- Terminate TLS at the load balancer or API gateway.
- Restrict network access to integration endpoints in non-dev environments.
- Many GET endpoints on orders and tasks are open in dev profiles — tighten for production exposure.

---

## 7. Configuration reference

| Variable | Purpose | Default |
|----------|---------|---------|
| `DATABASE_URL` | PostgreSQL JDBC URL | `jdbc:postgresql://127.0.0.1:5432/wfm` |
| `SERVER_PORT` | Backend listen port | `8080` |
| `JWT_SECRET_KEY` | HS256 signing secret | Dev default — **must change in prod** |
| `JWT_ACCESS_TOKEN_EXPIRE_MINUTES` | Token lifetime | `1440` |
| `BPMN_ENGINE_TYPE` | `embedded` or `spiff` | `spiff` |
| `BPMN_ENGINE_URL` | Spiff base URL | `http://localhost:8100` |
| `BPMN_ORCHESTRATION_MODE` | `blueprint` / `hybrid` / `full` | `hybrid` |
| `CRM_CALLBACK_URL` | Outbound work-order status | `http://localhost:9090/crm/api/v1/workOrderStatusCallback` |
| `CRM_CALLBACK_ENABLED` | Enable outbound callbacks | `true` |
| `CRM_CALLBACK_ENRICHMENT_ENABLED` | Add evidence/asset extensions | `true` |
| `WFM_INVENTORY_PROVIDER` | Inventory backend | `noop` |
| `UIM_BASE_URL` | Oracle UIM base URL | empty |
| `WFM_PLANNING_PROVIDER` | Planning backend | `noop` |
| `WFM_PLANNING_NOTIFY_URL` | HTTP POST target when provider=`http` | empty |
| `WFM_PLANNING_NOTIFY_EMAIL` | Optional global planner email list (build/deploy) | empty |
| `WFM_PLANNING_EMAIL_SUBJECT` | Subject template for notify payload | `WFM Planning Request — {workOrderId}/{taskId}` |
| `WFM_EVIDENCE_AUDIT_ENABLED` | AI evidence gate on complete | `false` |
| `WFM_CLOSURE_ENABLED` | Closure policy gates | `false` |
| `INTEGRATION_API_KEY` | Inbound ingest protection | empty (disabled) |
| `AUTO_ASSIGN_MAX_DISTANCE_KM` | Auto-assign radius | `12` |
| `EXPO_PUBLIC_WFM_BACKEND_URL` | Mobile API target | `http://localhost:8080` |
| `NEXT_PUBLIC_USE_BACKEND_PROXY` | WFMApp BFF proxy | `true` |
| `PAPERLESS_SERVICE_URL` | Document management proxy | `http://localhost:8020` |
| `WFM_AI_ENABLED` | AI scheduling agent | `false` |

Full list: `.env.sample` at repo root.

---

## 8. Local startup

```bash
cp .env.sample .env
./scripts/dev-up-postgres.sh
./scripts/seed-postgres.sh
./scripts/dev-run-backend.sh          # WFMBackend :8080

# Optional: CRM / UIM / BPMN stubs
docker compose --profile mocks up -d mock-gateway   # WireMock :9090

# Optional: admin UI
cd WFMApp && npm run dev              # :3000

# Optional: mobile app
cd WFMMobile && npm start
```

Verify:

```bash
curl http://localhost:8080/health
curl http://localhost:8080/swagger-ui.html
```
