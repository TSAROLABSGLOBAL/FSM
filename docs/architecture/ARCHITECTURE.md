# wfmIntegrated Architecture

> Generated: 2026-05-25. Scope: whole repository (`WFMBackend`, `WFMApp`, `WFMMobile`, `docker-compose.yml`, `scripts/`, CI). Evidence: code-first; narrative docs marked **Assumed** where not confirmed in code.

## Executive summary

**wfmIntegrated** is a field-service management (WFM) mono-repo: a **Spring Boot 3.5 monolith** (`WFMBackend`) exposes all REST APIs on port **8080**, backed by a single **PostgreSQL** database with **Flyway** migrations. **WFMApp** (Next.js 15) is the admin/command-center UI; **WFMMobile** (Expo) serves technicians, managers, and admins in the field. Clients historically targeted many Python microservices; the **current** runtime consolidates those domains into one JVM process. Optional external systems include a **Spiff BPMN** engine (`BPMN_ENGINE_URL`, default `:8100`) and **Paperless-ngx** for documents (`PAPERLESS_SERVICE_URL`). Local development uses **Docker Compose** for Postgres and shell scripts under `scripts/`; **Azure Pipelines** builds and tests `WFMBackend` on `main` / `develop`.

## System context

```mermaid
flowchart LR
  subgraph actors
    Admin[Admin / dispatcher]
    Tech[Field technician]
    IntSys[Customer / OSS integrations]
  end

  subgraph clients
    Web[WFMApp Next.js]
    Mobile[WFMMobile Expo]
  end

  subgraph platform
    API[WFMBackend :8080]
    DB[(PostgreSQL :5432)]
  end

  subgraph external
    BPMN[Spiff BPMN :8100]
    Paperless[Paperless-ngx :8020]
    Expo[Expo Push API]
  end

  Admin --> Web
  Tech --> Mobile
  IntSys -->|XML/OSM ingest| API
  Web -->|HTTPS / BFF proxy| API
  Mobile -->|JWT REST| API
  API --> DB
  API -.->|optional RestClient| BPMN
  API -.->|optional proxy| Paperless
  API -.->|push| Expo
```

| Actor / system | Interaction | Evidence |
|----------------|-------------|----------|
| Admin user | Browser → WFMApp → WFMBackend | **Verified** — `WFMApp/lib/api.ts`, `app/api/backend/` |
| Technician | Mobile app → WFMBackend | **Verified** — `WFMMobile/src/data/api/apiClient.ts` |
| Integrations | `POST /ingest/*` with optional API key | **Verified** — `IngestController`, `IntegrationApiKeyFilter` |
| Spiff BPMN | Process start / task complete / cancel | **Verified** — `SpiffBpmnEngineClient` |
| Paperless | Document REST via backend or Next proxy | **Verified** — `PaperlessProxyController`, WFMApp `/api/paperless/` |

## Containers / deployables

| Unit | Role | Tech | Ports / ingress | Notes |
|------|------|------|-----------------|-------|
| **WFMBackend** | All domain APIs, auth, ingest, BPMN adapter, paperless proxy | Java 25, Spring Boot 3.5, JPA, Flyway | `:8080` | Single deployable JAR; Docker image in `WFMBackend/Dockerfile` |
| **WFMApp** | Admin UI, BFF proxy, reports, BPMN modelling hooks | Next.js 15, React | `:3000` (dev) | `NEXT_PUBLIC_USE_BACKEND_PROXY=true` → same-origin `/api/backend/*` |
| **WFMMobile** | Field app (tasks, map, push, offline-oriented) | Expo / React Native | Expo dev server | `EXPO_PUBLIC_WFM_BACKEND_URL` → monolith |
| **postgres** | Operational datastore | PostgreSQL 16 | `:5432` | `docker-compose.yml` service `postgres` |
| **wfmbackend** (compose) | Optional containerized API | Same JAR | `:8080` | Profile alongside Postgres |
| **wfmbackend-seed** (compose) | One-shot seed | `spring.profiles.active=seed` | — | Compose profile `seed` |
| **Spiff BPMN** (external) | Workflow engine | Not in this repo | `:8100` (**Assumed** from `.env.sample`) | `BPMN_ENGINE_TYPE=spiff` (default) or `embedded` |
| **Paperless-ngx** (external) | Document management | Not in this repo | `:8020` (**Assumed**) | Proxied when URL configured |

## Service ownership (logical domains in monolith)

All rows share **one** deployable (`WFMBackend`) and **one** database schema (`V1__initial_schema.sql`). Package boundaries approximate former microservices.

| Domain | Owner package | API surface (representative) | Primary tables |
|--------|---------------|------------------------------|----------------|
| Auth | `config` | `/auth/login`, `/auth/verify` | *(in-memory / hardcoded users — no users table in Flyway)* |
| Orders | `order` | `/orders`, `/orders/{id}/details` | `orders` |
| Process / tasks (workflow) | `process` | `/process-instances`, `/task-instances`, `/processes/execute` | `process_instances`, `task_instances`, `process_rules` |
| Vendors / technicians | `vendor` | `/vendors`, `/technicians`, `/tasks/{id}/assign` | `vendors`, `technicians`, `leads` |
| Field task artifacts | `task` | `/api/v1/tasks/{id}/notes`, upload, documents | Uses task/order context; file storage in service layer |
| Scheduling (appointments) | `scheduling` | `/api/v1/appointments`, `/api/v1/config/scheduling` | `scheduling_appointments`, `scheduling_config` |
| Scheduler (analyst jobs) | `scheduler` | `/jobs`, `/analysts`, `/reports/orders/{id}/jobs-summary` | `jobs`, `analysts` |
| Notifications | `notification` | `/api/v1/notifications/*`, push register | `notifications`, `push_tokens` |
| Integration ingest | `integration` | `/ingest/xml`, `/ingest/osm` | Writes via `orders` + process orchestration |
| Paperless bridge | `paperless` | `/api/paperless/rest/**` | External system |
| Platform | `common`, `security` | `/health`, JWT filter, OpenAPI | — |

Entry point:

```7:13:WFMBackend/src/main/java/com/wfm/integrated/WfmIntegratedApplication.java
@SpringBootApplication
@ConfigurationPropertiesScan
public class WfmIntegratedApplication {

    public static void main(String[] args) {
        SpringApplication.run(WfmIntegratedApplication.class, args);
    }
}
```

## Dependencies

### Inbound (who calls WFMBackend)

| Client | Path | Auth |
|--------|------|------|
| WFMApp browser | `/api/backend/{service}/...` → `:8080` | JWT `Authorization: Bearer` on protected routes |
| WFMApp server routes | Direct `fetch` to internal URLs for reports/dashboard | Server env `*_SERVICE_INTERNAL_URL` |
| WFMMobile | Direct to `EXPO_PUBLIC_WFM_BACKEND_URL` or legacy per-service URLs | JWT via `apiClient.ts` interceptors |
| External ingest | `/ingest/**` | Optional `X-API-Key` when `INTEGRATION_API_KEY` set |

### Outbound (WFMBackend calls)

| Target | Mechanism | When |
|--------|-----------|------|
| PostgreSQL | JDBC / JPA | Always |
| Spiff BPMN | `RestClient` → `BPMN_ENGINE_URL` | `wfm.integration.bpmn.engine-type=spiff` (default) |
| Paperless-ngx | `RestClient` via `PaperlessProxyController` | When `PAPERLESS_SERVICE_URL` configured |
| Expo push | `ExpoPushSender` | Notifications; `EXPO_PUSH_MOCK=true` by default locally |
| “Vendor service” / “Order service” URLs | **In-process** adapters | `VendorServiceClient`, `OrderIntegrationClient` call local services, not HTTP — env URLs exist for parity only |

```mermaid
flowchart TB
  subgraph clients
    Web[WFMApp]
    Mob[WFMMobile]
    Ing[Integrations]
  end

  subgraph wfmbackend[WFMBackend monolith]
    OC[OrderService]
    PS[ProcessService]
    VS[VendorService]
    OIO[OrderIngestionOrchestrator]
    BPMN[BpmnEngineClient]
    PL[PaperlessProxy]
    NS[NotificationService]
  end

  PG[(PostgreSQL)]
  Spiff[Spiff BPMN]
  Pngx[Paperless]
  Push[Expo Push]

  Web --> wfmbackend
  Mob --> wfmbackend
  Ing --> wfmbackend
  OC --> PG
  PS --> PG
  VS --> PG
  OIO --> OC
  OIO --> PS
  PS --> BPMN
  BPMN -.-> Spiff
  PL -.-> Pngx
  NS -.-> Push
  PS --> VS
```

Configuration hub:

```32:55:WFMBackend/src/main/resources/application.yml
wfm:
  jwt:
    secret-key: ${JWT_SECRET_KEY:wfmv4-super-secret-jwt-key-change-in-production}
    algorithm: HS256
    access-token-expire-minutes: ${JWT_ACCESS_TOKEN_EXPIRE_MINUTES:1440}
  integration:
    bpmn:
      engine-type: ${BPMN_ENGINE_TYPE:spiff}
      base-url: ${BPMN_ENGINE_URL:http://localhost:8100}
    vendor:
      base-url: ${VENDOR_SERVICE_URL:http://localhost:8080}
    order:
      base-url: ${ORDER_SERVICE_URL:http://localhost:8080}
```

## Data ownership

| Store | Owner | Key entities | Access pattern |
|-------|-------|--------------|----------------|
| **PostgreSQL `wfm`** | WFMBackend (Flyway `db/migration`) | Vendors, technicians, orders, process/task instances, jobs, appointments, notifications | JPA entities (`*Document`), repositories; `ddl-auto: validate` |
| **Local / uploaded task files** | `task` module | Task notes, documents | Controller multipart + storage paths in service layer |
| **BPMN engine state** | External Spiff (when used) | Executions, BPMN task IDs | Sync HTTP; mirrored in `process_instances.execution_id`, `task_instances.bpmn_task_id` |
| **Paperless documents** | External Paperless | — | Proxied REST |

Schema is defined in a single migration:

```58:81:WFMBackend/src/main/resources/db/migration/V1__initial_schema.sql
CREATE TABLE orders (
    id VARCHAR(24) PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL,
    external_id VARCHAR(128) NOT NULL,
    ...
);

CREATE TABLE process_instances (
    id VARCHAR(24) PRIMARY KEY,
    ...
    order_id VARCHAR(24) REFERENCES orders(id),
    ...
);

CREATE TABLE task_instances (
    id VARCHAR(24) PRIMARY KEY,
    ...
    process_instance_id VARCHAR(24) REFERENCES process_instances(id),
    ...
);
```

**Note:** `orders` also stores denormalized JSONB (`processes`, `process_instances`, `identified_processes`) alongside normalized `process_instances` / `task_instances` rows — dual representation for API compatibility.

## Critical flows

### 1. Admin login (WFMApp → WFMBackend)

```mermaid
sequenceDiagram
  participant B as Browser
  participant N as WFMApp Next.js
  participant A as WFMBackend
  participant J as JwtService

  B->>N: POST /api/backend/auth/login
  N->>A: POST /auth/login
  A->>J: issue JWT
  J-->>A: access token
  A-->>N: TokenResponse
  N-->>B: Set cookie / store token
```

- **Verified:** `AuthController` (`/auth/login`), `JwtAuthenticationFilter` on subsequent requests.
- Proxy mapping adds `/auth` prefix when service is `auth` — see `WFMApp/app/api/backend/[service]/[...path]/route.ts`.
- WFMApp can use same-origin proxy when `NEXT_PUBLIC_USE_BACKEND_PROXY=true` (`WFMApp/lib/api.ts`).

### 2. Order creation and process identification

```mermaid
sequenceDiagram
  participant C as Client
  participant O as OrderService
  participant DB as PostgreSQL
  participant P as ProcessService
  participant B as BpmnEngineClient

  C->>O: POST /orders (authenticated)
  O->>DB: save OrderDocument
  O->>O: triggerProcessIdentification()
  O->>P: create process instances / tasks
  P->>B: startProcess (if applicable)
  B-->>P: tasks or empty
  alt BPMN empty
    P->>P: PredefinedTemplateTasks fallback
  end
  P->>DB: save instances
  O-->>C: OrderResponseDto
```

- **Verified:** `OrderService.createOrder` persists then calls `triggerProcessIdentification` (`order/service/OrderService.java`).
- Direct process rules (roofing, plumbing, fiber, etc.) are encoded in `OrderService` static `DIRECT_RULES`.

### 3. XML / OSM order ingest (integration)

```mermaid
sequenceDiagram
  participant Ext as External system
  participant I as IngestController
  participant F as IntegrationApiKeyFilter
  participant O as OrderIngestionOrchestrator
  participant DB as PostgreSQL

  Ext->>I: POST /ingest/xml or /ingest/osm
  I->>F: API key check (if configured)
  O->>O: parse + extraction rules
  O->>DB: order + process instances + tasks
  I-->>Ext: summary JSON
```

- **Verified:** `OrderIngestionOrchestrator.processIncomingOrder` chains `OrderProcessorService` → `OrderService.saveDocument` → `ProcessService` (`integration/ingestion/OrderIngestionOrchestrator.java`).
- **Assumed / partial:** Full OSM orchestration parity with legacy Python — `docs/phase0-parity-checklist.md` marks OSM as incomplete.

### 4. Process execution with BPMN and auto-assign

```mermaid
sequenceDiagram
  participant C as Client
  participant P as ProcessService
  participant B as BpmnEngineClient
  participant V as VendorServiceClient
  participant DB as PostgreSQL

  C->>P: POST /processes/execute
  P->>DB: create process_instances
  P->>B: startProcess
  B-->>P: executionId + tasks
  loop each task
    P->>DB: task_instances
    opt autoAssignTasks
      P->>V: findAvailableTechnicians + assign
    end
  end
  P-->>C: ProcessExecutionResponse
```

- **Verified:** `ProcessService.executeProcess` (`process/service/ProcessService.java` lines 83–137).
- BPMN client selection: `SpiffBpmnEngineClient` when `engine-type=spiff` (default); `EmbeddedBpmnEngineClient` returns empty tasks → template fallback.

### 5. Technician task completion (mobile)

```mermaid
sequenceDiagram
  participant M as WFMMobile
  participant A as WFMBackend
  participant P as ProcessService
  participant B as BpmnEngineClient

  M->>A: GET /technicians/{id}/task-instances (JWT)
  M->>A: POST /task-instances/{id}/complete
  P->>B: completeTask (best-effort)
  P->>DB: update status
  A-->>M: updated task
```

- Mobile uses monolith URL when `EXPO_PUBLIC_WFM_BACKEND_URL` is set (`WFMMobile/src/data/api/apiClient.ts` lines 60–80).
- Several **GET** process/task routes are `permitAll` in security config (see risks below).

## Deployment topology

### Local (developer machine)

```mermaid
flowchart TB
  subgraph host[Developer host]
    Scripts[scripts/dev-up*.sh]
    PGc[postgres container :5432]
    BE[WFMBackend :8080 bootRun or container]
    App[WFMApp :3000]
    Mob[WFMMobile Expo]
  end

  Scripts --> PGc
  Scripts --> BE
  App --> BE
  Mob --> BE
  BE --> PGc
```

| Concern | Mechanism | Evidence |
|---------|-----------|----------|
| Postgres | `docker compose up postgres` or `./scripts/dev-up-postgres.sh` | `docker-compose.yml` |
| Backend | `./scripts/dev-run-backend.sh` or `./gradlew bootRun` | `scripts/`, `README.md` |
| Seed data | `./scripts/seed-postgres.sh`, profile `seed` | `DatabaseSeedRunner`, compose `wfmbackend-seed` |
| Env | Root `.env` from `.env.sample` | `DATABASE_URL`, `JWT_SECRET_KEY`, BPMN/Paperless URLs |

### CI (Azure DevOps)

- **Verified:** `azure-pipelines.yml` — Java 25, `./gradlew test jacocoTestCoverageVerification`, `bootJar` on `main` / `develop`.
- WFMApp has a separate `WFMApp/azure-pipelines.yml` (not wired in root pipeline from this scan).

### Production (**Assumed**)

- README and compose imply containerized backend + managed Postgres; no Terraform/Kubernetes manifests in this repo.
- JWT secret and integration keys must be overridden — defaults in compose are dev-only.

## Security boundary

| Layer | Behavior | Evidence |
|-------|----------|----------|
| Session | Stateless JWT | `SecurityConfig` — `SessionCreationPolicy.STATELESS` |
| Public routes | Health, swagger, many GETs on orders/process/tasks, `/ingest/**` (key optional) | ```31:59:WFMBackend/src/main/java/com/wfm/integrated/security/SecurityConfig.java``` |
| Protected | `POST /orders`, most mutating vendor/scheduler paths, `/api/v1/*` tasks/notifications | `.authenticated()` on `anyRequest()` after explicit permits |
| Ingest | `IntegrationApiKeyFilter` only on `/ingest` when key configured | `IntegrationApiKeyFilter` |
| CORS | Enabled defaults | `CorsConfig` |

**Risk:** Broad `permitAll` on read APIs including `/orders`, `/task-instances`, `/process-instances` without authentication.

## Anti-patterns

| Issue | Location | Impact | Mitigation idea |
|-------|----------|--------|-----------------|
| Monolith posing as microservices in config | `application.yml` `VENDOR_SERVICE_URL` / `ORDER_SERVICE_URL`; WFMApp `API_CONFIG.*_SERVICE` names | Confusing ops, false expectation of network isolation | Rename to “module” or document invariants; single `WFM_BACKEND_URL` everywhere |
| Unauthenticated read surface | `SecurityConfig` permitAll lists | Data leak if API is Internet-exposed | Require JWT for reads in prod; tenant scoping |
| Dual order/process representation | `orders` JSONB + normalized tables | Drift, harder queries | Single source of truth + projections |
| In-memory auth users | `AuthService` hardcoded passwords | Not enterprise-ready | User store + IdP (Azure AD hooks exist in WFMApp env) |
| Legacy docs / comments | `WFMMobile/README.md` ports 8002–8013; `taskService.ts` header | Wrong local setup | Align docs with `:8080` monolith (README partially updated) |
| Optional ingest API key | Empty `INTEGRATION_API_KEY` skips check | Open ingest in dev if exposed | Require key in non-dev profiles |
| God-module coupling | `OrderService` → `ProcessService`; ingest orchestrator spans domains | Hard to split later | Domain events or clearer module APIs |
| WFMApp direct backend URLs in some components | e.g. `technician-assignment-dialog.tsx` uses `API_CONFIG.VENDOR_SERVICE` full URL in direct mode | CORS / exposure if misconfigured | Always use proxy in production |

## Scalability & reliability risks

| Risk | Evidence | Severity | Notes |
|------|----------|----------|-------|
| Single PostgreSQL for all domains | One Flyway schema, one datasource | High at scale | Vertical scale first; sharding not designed |
| Synchronous BPMN on request thread | `ProcessService.executeProcess` → `bpmnEngineClient.startProcess` | Medium | Timeouts depend on Spiff; failures logged, template fallback |
| No circuit breaker on BPMN/Paperless | `SpiffBpmnEngineClient` catches `RestClientException`, returns empty | Medium | Silent degradation to templates |
| Unbounded list endpoints | `GET /orders`, `/vendors` accept `limit` query — verify defaults in controllers | Medium | Audit default limits |
| Push fan-out | `NotificationService` + Expo | Medium | Mock mode default `EXPO_PUSH_MOCK=true` |
| Scheduler job overlap | `SchedulerEngine` / job scheduling | Low–Medium | Needs idempotency review for multi-instance deploy |
| Single JVM blast radius | All domains in one process | Medium | Acceptable for current phase; blocks independent scaling |
| Flyway single migration | Only `V1__initial_schema.sql` | Low now | Future migrations must be coordinated |

## WFMApp BFF / proxy model

When `NEXT_PUBLIC_USE_BACKEND_PROXY=true`, the browser only talks to Next.js; the server forwards to `WFMBackend`:

```6:41:WFMApp/app/api/backend/[service]/[...path]/route.ts
function getInternalBaseUrl(service: string): string | null {
  const defaults: Record<string, string> = {
    order: 'http://localhost:8080',
    process: 'http://localhost:8080',
    vendor: 'http://localhost:8080',
    auth: 'http://localhost:8080',
    ...
  };
  ...
}
```

Service names (`order`, `process`, `vendor`, …) are **legacy labels**; all defaults point to the same monolith port.

## BPMN engine modes

| `BPMN_ENGINE_TYPE` | Implementation | Behavior |
|--------------------|----------------|----------|
| `spiff` (default) | `SpiffBpmnEngineClient` | HTTP to `BPMN_ENGINE_URL`; on failure returns empty tasks |
| `embedded` | `EmbeddedBpmnEngineClient` | No-op engine; always triggers template fallback in `ProcessService` |

```19:24:WFMBackend/src/main/java/com/wfm/integrated/bpmn/SpiffBpmnEngineClient.java
@ConditionalOnProperty(
        prefix = "wfm.integration.bpmn",
        name = "engine-type",
        havingValue = "spiff",
        matchIfMissing = true)
```

## Doc vs code mismatches

| Doc / comment | Code reality | Status |
|---------------|--------------|--------|
| WFMMobile `taskService.ts` header (ports 8010, 8009) | Monolith `:8080` when `EXPO_PUBLIC_WFM_BACKEND_URL` set | Stale comment |
| WFMMobile README sections on 8002–8013 | Later sections describe `:8080` monolith | Mixed |
| README “wfmProcess BPMN :8010” | `.env.sample` uses `BPMN_ENGINE_URL=:8100` | Port mismatch — treat **8100** as configured default |
| WFMApp `reports/route.ts` fallback `localhost:8010` | Monolith is `:8080` | Stale fallback if env unset |
| Phase 0 parity checklist OSM ingest | Partial Java implementation | See `docs/phase0-parity-checklist.md` |
| Historical Python microservices architecture | Not present in this repo | **Assumed** legacy; superseded by `WFMBackend` |

## Assumptions & open questions

- **Assumed:** Production deploys WFMBackend as a container behind a load balancer with managed PostgreSQL; no IaC in repo to confirm.
- **Assumed:** Spiff BPMN and Paperless run from sibling `wfmUnified` repo per `.env.sample` comments.
- **Assumed:** Multi-tenant isolation relies on `tenant_id` columns; enforcement depth not fully audited in this pass.
- **Open:** Will auth move to Azure AD only (WFMApp has `NEXT_PUBLIC_AZURE_*`) vs backend JWT users?
- **Open:** Target state for BPMN — external Spiff vs embedded Java engine?
- **Open:** File/blob storage strategy for task documents at scale (local disk vs object store)?

## Related documentation

| Path | Purpose |
|------|---------|
| [README.md](../../README.md) | Clone, env, quick start |
| [docs/phase0-parity-checklist.md](../phase0-parity-checklist.md) | Python → Java parity tracking |
| [WFMBackend/README.md](../../WFMBackend/README.md) | Backend build & test |
| [WFMMobile/README.md](../../WFMMobile/README.md) | Mobile setup (verify port sections) |

## Appendix: HTTP API inventory (WFMBackend)

| Controller | Base path | Notes |
|------------|-----------|-------|
| `HealthController` | `/health` | Liveness |
| `AuthController` | `/auth/*` | Login, verify |
| `OrderController` | `/orders` | CRUD + details + refresh-progress |
| `ProcessController` | `/process-*`, `/task-instances`, `/processes/execute` | Workflow |
| `VendorController` | `/vendors`, `/technicians`, `/leads`, `/tasks/{id}/assign` | Workforce |
| `TaskController` | `/api/v1/tasks` | Notes, documents |
| `SchedulingController` | `/api/v1/appointments`, `/api/v1/scheduling/health` | Appointment booking |
| `SchedulerController` | `/jobs`, `/analysts`, `/scheduler/health` | Analyst scheduling |
| `NotificationController` | `/api/v1/notifications` | In-app + Expo push |
| `IngestController` | `/ingest` | XML/OSM integration |
| `PaperlessProxyController` | `/api/paperless/rest/**` | Forward to Paperless |

OpenAPI: `/swagger-ui.html`, `/v3/api-docs` (permitAll in dev).
