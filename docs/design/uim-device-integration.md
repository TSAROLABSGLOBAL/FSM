# WFM ↔ Oracle UIM Device Integration — Design Document

> **Version:** 1.0  
> **Date:** 2026-06-10  
> **Scope:** WFMBackend, WFMMobile, WFMApp (read-only visibility), Oracle UIM 8.0 REST API (v4)  
> **Status:** Proposed design (not yet implemented)

---

## 1. Executive Summary

This document defines how the WFM platform integrates with **Oracle Unified Inventory Management (UIM)** so field technicians can search physical inventory, reserve devices against work orders/tasks, and drive UIM lifecycle transitions on task completion or cancellation.

Today, WFM has **no device/inventory domain**. Technicians work on **task instances** (`WFMMobile` → `WFMBackend` `/me/task-instances`, `/task-instances/{id}/complete`). Physical equipment appears only in mock WFMApp operations pages. UIM becomes the **system of record** for device state; WFM stores **assignment linkage and orchestration state** only.

### Target capabilities

| # | Capability | UIM effect | WFM trigger |
|---|------------|------------|-------------|
| 1 | Search device by part number or UIM resource ID | Read-only query | Mobile search UI |
| 2 | Assign device to work order / task | `resourceStatus` → **Reserved** via reservation API | Mobile assign action |
| 3 | Complete work order / task | `lifecycleState` → **INSTALLED** (and assignment consumed where applicable) | Task/process completion |
| 4 | Cancel work order / task | Unreserve → `resourceStatus` **Available**, device open again | Process/task cancellation |

---

## 2. Current State Analysis

### 2.1 WFMBackend (Verified)

| Area | Finding | Evidence |
|------|---------|----------|
| Work order model | Orders (`OrderDocument`) contain process instances and tasks | `order/domain/OrderDocument.java` |
| Task completion | `ProcessService.completeTask()` sets status `completed`, saves `output_data`, cascades to process/order | `process/service/ProcessService.java` |
| Cancellation | `ProcessService.cancelProcessInstance()` sets process + non-terminal tasks to `cancelled` | Same file |
| External integration pattern | `RestClient` adapters behind interfaces (`BpmnEngineClient`, `SpiffBpmnEngineClient`) | `bpmn/SpiffBpmnEngineClient.java` |
| Config pattern | `IntegrationProperties` + `application.yml` under `wfm.integration.*` | `config/IntegrationProperties.java` |
| Device/inventory | **None** — no entities, tables, or APIs | Repo-wide search |

**Mobile-facing endpoints today:**

- `GET /me/task-instances` — technician task list
- `GET /task-instances/{id}` — task detail
- `POST /task-instances/{id}/complete` — completion with optional `outputData`
- `PUT /task-instances/{id}` — status updates (reject, etc.)
- `POST /process-instances/{instanceId}/cancel` — process cancellation (dispatcher; not exposed on mobile today)

### 2.2 WFMMobile (Verified)

| Area | Finding |
|------|---------|
| Task-centric UX | `TaskListScreen`, `TaskDetailScreen`, `TaskMapScreen` |
| API layer | `taskService.ts` → `processApiClient` (monolith `:8080`) |
| Device/equipment | **Not implemented**; `orderApiClient` configured but unused |
| Completion | `taskService.completeTask()` → `POST /task-instances/{id}/complete` |
| Cancellation | Technicians use **Reject** (`status: rejected`); no order-level cancel |

### 2.3 WFMApp (Verified)

| Area | Finding |
|------|---------|
| Work orders | Live at `/orders` via `order-service.ts` |
| Inventory | Mock-only at `app/operations/inventory/page.tsx` |
| Integration | BFF proxy `/api/backend/*` → WFMBackend |

WFMApp is **out of scope for phase 1 UX** but should display device assignments on order/task detail once backend exposes them.

### 2.4 Oracle UIM REST API (Verified from Oracle docs)

**Base URL pattern** ([Send Requests](https://docs.oracle.com/en/industries/communications/uim/8.0/rest-api/send-requests.html)):

```
http://{host}:{port}/Inventory/RSOpenAPI/resourceInventoryManagement/{version}/{resourceType}
```

- UIM 8.0 → API version **`v4`**
- Auth: **HTTP Basic** (`Authorization: Basic base64(user:password)`)
- PATCH content types: `application/merge-patch+json` or `application/json-patch+json`

**Key resource endpoints** ([Resource REST](https://docs.oracle.com/en/industries/communications/uim/8.0/rest-api/api-resource.html)):

| Operation | Method | Path |
|-----------|--------|------|
| Search (generic) | GET | `/resource?@type=...&...` |
| Get by ID | GET | `/resource/{id}` |
| Update | PATCH | `/resource/{id}` |
| Search physical devices | GET | `/physicalDevice?...` |
| Search equipment | GET | `/equipment?partNumber=...&serialNumber=...` |
| Search logical devices | GET | `/logicalDevice?partNumber=...` |
| Reserve resource | POST | `/resourceReservation/{reservationNumber}/reserveResource` |
| Unreserve resources | POST | `/resourceReservation/unreserveResources` |
| Delete reservation | DELETE | `/resourceReservation/{reservationNumber}` |

**UIM state model** (two orthogonal dimensions):

| Field | Purpose | Relevant values |
|-------|---------|-----------------|
| `resourceStatus` | Reservation flag (read-only on resource; set by reservation API) | `Available`, `Reserved`, `Standby`, `Alarm`, `Suspended`, `Unknown` |
| `lifecycleState` | Inventory lifecycle | `INSTALLED`, `PLANNED`, `UNAVAILABLE`, `PENDING_INSTALL`, `PENDING_AVAILABLE`, `END_OF_LIFE`, … |
| `lifecycleSubState` | Assignment sub-state | `UNASSIGNED`, `ASSIGNED`, `PENDING_ASSIGN`, `PENDING_UNASSIGN`, … |

> **Note:** UIM does not expose a `CONSUMED` value on `lifecycleState`. “Consumed” in operations language maps to **`lifecycleState: INSTALLED`** plus assignment consumption (`lifecycleSubState: ASSIGNED` or service assignment APIs), per [Life Cycles and Statuses](https://docs.oracle.com/en/industries/communications/uim/7.6.0/concepts/life-cycles-and-statuses1.html). Tenant-specific Design Studio rules may add characteristics; validate against your UIM deployment.

**Search criteria** ([Get Resources](https://docs.oracle.com/en/industries/communications/uim/8.0/rest-api/op-resource-get.html)):

- `@type` — **required for optimal results** (e.g. `PhysicalDevice`, `Equipment`, `LogicalDevice`)
- `partNumber`, `serialNumber`, `name`, `lifecycleState`, `lifecycleSubState`, `resourceSpecification.name`
- `resourceCharacteristic.{charName}=value` for custom attributes (e.g. scanned barcode)
- Operators: `.eq`, `.gte`, `.lte`, `.regex`
- Pagination: `limit` (default 200, max 10000), `offset`; response header `X-TOTAL-COUNT`

**Part ID vs Part Number:**

| User term | UIM mapping | Search approach |
|-----------|-------------|-----------------|
| Part number | `partNumber` attribute on PhysicalDevice, Equipment, LogicalDevice | `GET /physicalDevice?partNumber={value}&resourceStatus=Available` |
| Part ID / Resource ID | UIM `id` field | `GET /resource/{id}` or `GET /physicalDevice/{id}` |

---

## 3. Design Principles

1. **UIM is system of record** for inventory state; WFM never mirrors full device catalog.
2. **Mobile never calls UIM directly** — all calls go through WFMBackend (credentials, auditing, business rules).
3. **Follow existing adapter pattern** — `UimInventoryClient` interface + `UimRestInventoryClient` implementation, configured like BPMN client.
4. **Idempotent orchestration** — WFM tracks reservation rows locally; retries safe on network failure.
5. **Fail closed on assign** — if UIM reserve fails, WFM does not record assignment.
6. **Eventual consistency on complete/cancel** — task state and UIM state updated in one transaction where possible; compensating actions on partial failure.
7. **Multi-type resources** — support `PhysicalDevice`, `Equipment`, and extensible `@type` list from UIM.

---

## 4. Target Architecture

```mermaid
flowchart TB
  subgraph clients
    Mobile[WFMMobile]
    Web[WFMApp optional]
  end

  subgraph wfm [WFMBackend :8080]
    API[Device Integration API]
    Svc[UimDeviceOrchestrationService]
    Client[UimInventoryClient]
    DB[(PostgreSQL)]
    Hook[ProcessService lifecycle hooks]
  end

  subgraph uim [Oracle UIM]
    Res[/resource /physicalDevice /equipment]
    Resv[/resourceReservation]
  end

  Mobile -->|JWT| API
  Web -.->|JWT BFF| API
  API --> Svc
  Svc --> Client
  Svc --> DB
  Hook --> Svc
  Client -->|Basic Auth REST v4| Res
  Client --> Resv
```

### 4.1 Component responsibilities

| Component | Responsibility |
|-----------|----------------|
| `UimInventoryClient` | Low-level REST: search, get, patch, reserve, unreserve |
| `UimDeviceOrchestrationService` | Business rules: eligibility, reservation number strategy, state transitions |
| `TaskDeviceAssignmentRepository` | Persist WFM-side assignment + sync status |
| `DeviceIntegrationController` | Mobile/admin REST API |
| `UimDeviceLifecycleListener` | Hooks on task complete, process cancel, order terminal states |
| `WFMMobile` device module | Search, scan, assign UI on task detail |
| `WFMApp` (phase 2) | Read-only assignment panel on order/task detail |

---

## 5. WFM Data Model (New)

### 5.1 Table: `task_device_assignments`

Tracks WFM ↔ UIM linkage. UIM remains authoritative for device state.

```sql
CREATE TABLE task_device_assignments (
    id                  VARCHAR(64) PRIMARY KEY,
    tenant_id           VARCHAR(64) NOT NULL,
    order_id            VARCHAR(64) NOT NULL,
    process_instance_id VARCHAR(64) NOT NULL,
    task_instance_id    VARCHAR(64) NOT NULL,
    uim_resource_id     VARCHAR(128) NOT NULL,
    uim_resource_type   VARCHAR(64) NOT NULL,  -- PhysicalDevice, Equipment, ...
    uim_resource_name   VARCHAR(256),
    part_number         VARCHAR(128),
    serial_number       VARCHAR(128),
    reservation_number  VARCHAR(128) NOT NULL,
    assignment_status   VARCHAR(32) NOT NULL,  -- reserved | installed | released | failed
    reserved_at         TIMESTAMPTZ NOT NULL,
    reserved_by         VARCHAR(128),          -- technician user id / email
    installed_at        TIMESTAMPTZ,
    released_at         TIMESTAMPTZ,
    last_uim_sync_at    TIMESTAMPTZ,
    last_error          TEXT,
    metadata            JSONB DEFAULT '{}',
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_tda_task ON task_device_assignments(task_instance_id);
CREATE INDEX idx_tda_order ON task_device_assignments(order_id);
CREATE INDEX idx_tda_uim_resource ON task_device_assignments(uim_resource_id);
CREATE UNIQUE INDEX uq_tda_active_resource
    ON task_device_assignments(uim_resource_id)
    WHERE assignment_status = 'reserved';
```

**Assignment status state machine:**

```mermaid
stateDiagram-v2
    [*] --> reserved: assign (UIM reserve OK)
    reserved --> installed: task/process complete
    reserved --> released: cancel / unassign
    reserved --> failed: UIM sync error (manual recovery)
    installed --> [*]
    released --> [*]
```

### 5.2 Optional: `uim_integration_audit`

Append-only log of every UIM request/response for compliance and replay (recommended for production).

---

## 6. Configuration

Add to `application.yml`:

```yaml
wfm:
  integration:
    uim:
      enabled: ${UIM_INTEGRATION_ENABLED:false}
      base-url: ${UIM_BASE_URL:http://localhost:7001/Inventory/RSOpenAPI/resourceInventoryManagement/v4}
      username: ${UIM_USERNAME:}
      password: ${UIM_PASSWORD:}
      connect-timeout-ms: 5000
      read-timeout-ms: 30000
      default-reservation-type: Shortterm   # Longterm | Shortterm
      reservation-expiry-days: 7
      searchable-types: PhysicalDevice,Equipment,LogicalDevice
      install-lifecycle-state: INSTALLED    # tenant override
      available-filter:
        resource-status: Available
        lifecycle-sub-state: UNASSIGNED     # "open" device
```

Extend `IntegrationProperties` with `Uim` record (mirrors `Bpmn` pattern).

---

## 7. API Design — WFMBackend

Base path: **`/api/v1/inventory`** (JWT required; technician role for assign/search).

### 7.1 Search devices

```
GET /api/v1/inventory/devices/search
```

| Query param | Required | Description |
|-------------|----------|-------------|
| `q` | one of q / partNumber / resourceId | Free-text (part number or serial) |
| `partNumber` | | Exact or prefix match |
| `resourceId` | | UIM resource ID (part id) |
| `type` | | `PhysicalDevice`, `Equipment`, `LogicalDevice`, or `all` |
| `availableOnly` | | default `true` — filters `resourceStatus=Available` |
| `limit` / `offset` | | Pagination |

**Backend behavior:**

1. If `resourceId` present → `GET /resource/{id}` (or type-specific GET).
2. Else fan-out search across configured `searchable-types` (parallel calls with `limit`).
3. Filter out `resourceStatus != Available` when `availableOnly=true`.
4. Exclude resources with active WFM `assignment_status=reserved` (belt-and-suspenders).

**Response:**

```json
{
  "items": [
    {
      "resourceId": "4-1650004",
      "type": "PhysicalDevice",
      "name": "ONT-GPON",
      "partNumber": "ONT-3200",
      "serialNumber": "SN123456",
      "vendorName": "Nokia",
      "modelNumber": "G-010G-A",
      "resourceStatus": "Available",
      "lifecycleState": "UNAVAILABLE",
      "lifecycleSubState": "UNASSIGNED",
      "href": "http://uim/.../resource/4-1650004"
    }
  ],
  "total": 1,
  "limit": 20,
  "offset": 0
}
```

**UIM mapping examples:**

```
GET {base}/physicalDevice?partNumber=ONT-3200&resourceStatus=Available&lifecycleSubState=UNASSIGNED&limit=20
GET {base}/equipment?serialNumber=SN123456&resourceStatus=Available
GET {base}/resource/4-1650004
```

### 7.2 Assign device to task (reserve in UIM)

```
POST /api/v1/inventory/tasks/{taskId}/devices
```

**Request:**

```json
{
  "resourceId": "4-1650004",
  "resourceType": "PhysicalDevice",
  "partNumber": "ONT-3200",
  "serialNumber": "SN123456"
}
```

**Backend flow:**

```mermaid
sequenceDiagram
  participant M as WFMMobile
  participant W as WFMBackend
  participant DB as PostgreSQL
  participant U as Oracle UIM

  M->>W: POST /tasks/{taskId}/devices
  W->>W: Validate task (assigned to caller, not completed)
  W->>U: GET /resource/{resourceId}
  U-->>W: resource (must be Available)
  W->>U: POST /resourceReservation/{reservationNumber}/reserveResource
  Note over W,U: reservedForType=Order, reservedFor=orderId
  U-->>W: 200 reserved
  W->>DB: INSERT task_device_assignments (reserved)
  W-->>M: 201 assignment
```

**Reservation number strategy:**

```
reservationNumber = "WFM-{tenantId}-{orderId}-{taskId}"
```

(Max length per UIM constraints — truncate/hash if needed.)

**UIM reserve payload** ([reserveResource](https://docs.oracle.com/en/industries/communications/uim/8.0.1/rest-api/op-resourcereservation-reservationnumber-reserveresource-post.html)):

```json
{
  "reservationNumber": "WFM-default-ORD-001-TASK-42",
  "resourceId": "4-1650004",
  "@type": "PhysicalDevice",
  "reservationType": "Shortterm",
  "startDate": "2026-06-10",
  "expiryDate": "2026-06-17",
  "reservedForType": "Order",
  "reservedFor": "ORD-001",
  "reason": "WFM field assignment by tech@example.com"
}
```

**Error cases:**

| Condition | HTTP | Action |
|-----------|------|--------|
| Resource not Available | 409 | Do not assign |
| Already reserved in WFM | 409 | Return existing assignment |
| UIM reserve fails | 502 | No DB row |
| Task completed/cancelled | 400 | Reject |

### 7.3 List assignments for task

```
GET /api/v1/inventory/tasks/{taskId}/devices
```

Returns assignments for task (all statuses). Used by mobile task detail and WFMApp.

### 7.4 Unassign device (manual release before completion)

```
DELETE /api/v1/inventory/tasks/{taskId}/devices/{assignmentId}
```

Calls UIM `POST /resourceReservation/unreserveResources` with `[{ "id": resourceId }]`, sets `assignment_status=released`.

### 7.5 Internal — no direct mobile exposure

Lifecycle transitions invoked from `ProcessService` hooks, not standalone mobile APIs.

---

## 8. Lifecycle Integration Hooks

### 8.1 Task completion → Install / Consume in UIM

**Trigger:** `ProcessService.completeTask()` after task saved as `completed`.

```mermaid
sequenceDiagram
  participant M as WFMMobile
  participant W as ProcessService
  participant O as UimDeviceOrchestrationService
  participant U as Oracle UIM

  M->>W: POST /task-instances/{id}/complete
  W->>W: Save task completed
  W->>O: onTaskCompleted(taskId)
  O->>O: Load assignments (status=reserved)
  loop each device
    O->>U: PATCH /physicalDevice/{id} merge-patch
    Note over O,U: lifecycleState=INSTALLED (+ tenant fields)
    O->>U: POST /resourceReservation/unreserveResources (optional)
    Note over O,U: Clear reservation after install — tenant policy
    O->>O: assignment_status=installed
  end
  W->>W: checkAndCompleteProcess / Order
```

**UIM PATCH example** ([Update Physical Device](https://docs.oracle.com/en/industries/communications/uim/8.0.1/rest-api/op-physicaldevice-id-patch.html)):

```http
PATCH /physicalDevice/4-1650004
Content-Type: application/merge-patch+json

{
  "lifecycleState": "INSTALLED",
  "lifecycleSubState": "ASSIGNED"
}
```

Include in `output_data` on task complete (for audit):

```json
{
  "installedDevices": [
    { "resourceId": "4-1650004", "partNumber": "ONT-3200", "serialNumber": "SN123456" }
  ]
}
```

**Order-level completion:** When all tasks in a process complete and order reaches `completed`, a secondary sweep installs any remaining `reserved` devices linked to the order (safety net).

**Policy note:** Some tenants keep reservation until service activation; make **post-install unreserve** configurable (`wfm.integration.uim.unreserve-on-install: true|false`).

### 8.2 Process / task cancellation → Release reservation

**Triggers:**

| Event | WFM entry point | Scope |
|-------|-----------------|-------|
| Process cancelled | `ProcessService.cancelProcessInstance()` | All `reserved` devices on process tasks |
| Task cancelled | `PUT /task-instances/{id}` status `cancelled` | Devices on that task |
| Task rejected | `PUT` status `rejected` | **Configurable** — default release |
| Manual unassign | DELETE device API | Single device |

```mermaid
sequenceDiagram
  participant W as ProcessService
  participant O as UimDeviceOrchestrationService
  participant U as Oracle UIM

  W->>W: cancelProcessInstance
  W->>O: onProcessCancelled(processId)
  O->>O: Find reserved assignments
  O->>U: POST /resourceReservation/unreserveResources
  U-->>O: 204
  O->>O: assignment_status=released
```

**UIM unreserve** ([unreserveResources](https://docs.oracle.com/en/industries/communications/uim/8.0.1/rest-api/op-resourcereservation-unreserveresources-post.html)):

```json
[{ "id": "4-1650004" }]
```

After unreserve, UIM sets `resourceStatus` back to **Available** (device open for other technicians).

### 8.3 Hook implementation sketch

```java
// In ProcessService.completeTask(), after taskRepository.save:
if (uimProperties.enabled()) {
    uimDeviceOrchestrationService.onTaskCompleted(task.getId(), task.getTenantId());
}

// In ProcessService.cancelProcessInstance(), after tasks cancelled:
if (uimProperties.enabled()) {
    uimDeviceOrchestrationService.onProcessCancelled(instanceId, tenantId);
}
```

Use `@TransactionalEventListener(phase = AFTER_COMMIT)` if UIM calls should not roll back task completion on UIM outage — with compensating retry job (recommended).

---

## 9. WFMMobile UX Design

### 9.1 Entry points

| Screen | Change |
|--------|--------|
| `TaskDetailScreen` | New **Devices** section: list assigned devices + **Add Device** |
| New `DeviceSearchScreen` | Search by part number, scan barcode (serial), or enter UIM ID |
| New `DeviceConfirmScreen` | Confirm assign → calls reserve API |

### 9.2 User flow

```mermaid
flowchart LR
    A[Task Detail] --> B[Add Device]
    B --> C{Input method}
    C -->|Type| D[Search by part number]
    C -->|Scan| E[Barcode / serial scan]
    C -->|ID| F[Enter UIM resource ID]
    D --> G[Results list]
    E --> G
    F --> G
    G --> H[Confirm Assign]
    H --> I[POST /tasks/taskId/devices]
    I --> J[Show Reserved badge]
```

### 9.3 New mobile service

`WFMMobile/src/data/api/inventoryService.ts`:

| Method | Backend call |
|--------|--------------|
| `searchDevices(params)` | `GET /api/v1/inventory/devices/search` |
| `getTaskDevices(taskId)` | `GET /api/v1/inventory/tasks/{taskId}/devices` |
| `assignDevice(taskId, body)` | `POST /api/v1/inventory/tasks/{taskId}/devices` |
| `unassignDevice(taskId, assignmentId)` | `DELETE .../devices/{assignmentId}` |

Use existing `processApiClient` or dedicated `inventoryApiClient` on same base URL.

### 9.4 UI states

| Badge | Meaning |
|-------|---------|
| Available | Search result ready to assign |
| Reserved | Assigned to this task (WFM + UIM) |
| Installed | Task completed; device consumed |
| Sync error | UIM call failed; show retry |

### 9.5 Completion integration

No mobile change required if backend hooks handle install on `completeTask`. Optionally show confirmation: *"Completing task will mark N device(s) as installed in inventory."*

---

## 10. WFMApp (Phase 2 — Read-only)

| Location | Feature |
|----------|---------|
| `app/orders/[id]/page.tsx` | Panel: devices reserved/installed per order |
| `components/task-details-modal.tsx` | Device list on task |
| Replace `app/operations/inventory/page.tsx` mock | Link to real search (dispatcher role) |

New `lib/inventory-service.ts` mirroring mobile API.

---

## 11. UIM Client Implementation

### 11.1 Package structure

```
WFMBackend/src/main/java/com/wfm/integrated/integration/uim/
  UimInventoryClient.java          # interface
  UimRestInventoryClient.java      # RestClient implementation
  dto/
    UimResourceDto.java
    UimReserveRequest.java
    UimSearchCriteria.java
  UimDeviceOrchestrationService.java
  UimDeviceLifecycleListener.java
  domain/
    TaskDeviceAssignmentDocument.java
  repository/
    TaskDeviceAssignmentRepository.java
  web/
    DeviceIntegrationController.java
  config/
    UimIntegrationConfiguration.java
```

### 11.2 RestClient pattern (align with SpiffBpmnEngineClient)

```java
@Component
@ConditionalOnProperty(prefix = "wfm.integration.uim", name = "enabled", havingValue = "true")
public class UimRestInventoryClient implements UimInventoryClient {

    private final RestClient restClient;

    public UimRestInventoryClient(UimProperties props, RestClient.Builder builder) {
        this.restClient = builder
            .baseUrl(props.baseUrl())
            .defaultHeaders(h -> h.setBasicAuth(props.username(), props.password()))
            .build();
    }

    public List<UimResourceDto> searchPhysicalDevices(Map<String, String> query) { ... }
    public UimResourceDto getResource(String id) { ... }
    public void reserveResource(String reservationNumber, UimReserveRequest body) { ... }
    public void unreserveResources(List<String> resourceIds) { ... }
    public void patchResource(String type, String id, Map<String, Object> patch) { ... }
}
```

### 11.3 Type-specific PATCH routing

| `@type` | PATCH path |
|---------|------------|
| PhysicalDevice | `/physicalDevice/{id}` |
| Equipment | `/equipment/{id}` |
| LogicalDevice | `/logicalDevice/{id}` |
| Other | `/resource/{id}` |

---

## 12. Error Handling & Resilience

| Scenario | Strategy |
|----------|----------|
| UIM down on search | 503 to mobile; cached empty results not acceptable |
| UIM down on reserve | Fail assignment; no DB row |
| UIM down on complete | Task stays completed; assignment `failed` + retry job |
| Duplicate reserve race | UIM returns error; WFM unique index on active resource |
| Stale reservation expiry | Scheduled job: find `reserved` past `expiryDate`, unreserve or alert |
| Partial multi-device complete | Per-device status; manual retry endpoint for admins |

**Retry job (recommended):** `@Scheduled` sweep of `assignment_status IN ('reserved','failed')` with `last_uim_sync_at` stale, re-attempt install/release.

---

## 13. Security

| Concern | Mitigation |
|---------|------------|
| UIM credentials | Server-side only; never in mobile |
| Technician authorization | JWT; assign only on tasks assigned to caller (or unassigned self-assign policy) |
| Audit | `reserved_by`, `uim_integration_audit`, correlation IDs |
| Rate limiting | Backend throttle on search (prevent UIM overload) |
| PII in logs | Redact serial numbers in debug logs if required |

---

## 14. Testing Strategy

| Layer | Tests |
|-------|-------|
| Unit | Orchestration service with mocked `UimInventoryClient` |
| Contract | WireMock stubs from Oracle doc examples |
| Integration | Testcontainers optional; UIM sandbox env |
| Mobile | Mock `inventoryService`; E2E against backend WireMock |
| E2E | Postman collection: search → assign → complete → verify PATCH |

Extend `WFMBackend/postman/` with **WFM-UIM-Device-API** collection.

---

## 15. Rollout Phases

| Phase | Deliverables |
|-------|--------------|
| **P0 — Foundation** | Flyway migration, `UimInventoryClient`, config, search + assign APIs |
| **P1 — Mobile** | Device search/assign on `TaskDetailScreen`; barcode scan |
| **P2 — Lifecycle** | Hooks on complete/cancel; retry job |
| **P3 — WFMApp** | Order/task device visibility; replace mock inventory |
| **P4 — Hardening** | Audit log, metrics, admin recovery UI |

Feature flag: `wfm.integration.uim.enabled=false` default until UIM sandbox validated.

---

## 16. Open Questions / Tenant Decisions

| # | Question | Impact |
|---|----------|--------|
| 1 | Exact `lifecycleState` for warehouse "available" devices? (`UNAVAILABLE` + `UNASSIGNED` vs `PLANNED`) | Search filters |
| 2 | Unreserve on install vs keep reservation until service activation? | Complete flow |
| 3 | Should **Reject** release devices? | Cancel mapping |
| 4 | Support multiple devices per task? | UI + data model (yes — recommended) |
| 5 | Service assignment APIs needed for true "consumed"? | May require additional UIM APIs beyond PATCH |
| 6 | Custom characteristics for barcode? | `resourceCharacteristic.{name}` in search |
| 7 | Reservation expiry policy | Shortterm vs Longterm |

Validate all state transitions in **target UIM 8.0 sandbox** before production.

---

## 17. Reference Links

| Resource | URL |
|----------|-----|
| UIM Resource API | https://docs.oracle.com/en/industries/communications/uim/8.0/rest-api/api-resource.html |
| Get Resources (search) | https://docs.oracle.com/en/industries/communications/uim/8.0/rest-api/op-resource-get.html |
| Get Equipment | https://docs.oracle.com/en/industries/communications/uim/8.0.1/rest-api/op-equipment-get.html |
| Reserve Resource | https://docs.oracle.com/en/industries/communications/uim/8.0/rest-api/api-resource-reservation.html |
| Unreserve Resources | https://docs.oracle.com/en/industries/communications/uim/8.0.1/rest-api/op-resourcereservation-unreserveresources-post.html |
| PATCH Resource | https://docs.oracle.com/en/industries/communications/uim/8.0/rest-api/op-resource-id-patch.html |
| PATCH Physical Device | https://docs.oracle.com/en/industries/communications/uim/8.0.1/rest-api/op-physicaldevice-id-patch.html |
| Send Requests / URL structure | https://docs.oracle.com/en/industries/communications/uim/8.0/rest-api/send-requests.html |
| Life Cycles and Statuses | https://docs.oracle.com/en/industries/communications/uim/7.6.0/concepts/life-cycles-and-statuses1.html |

---

## 18. Appendix — Status Mapping Summary

| Business intent | UIM `resourceStatus` | UIM `lifecycleState` | UIM `lifecycleSubState` | API action |
|-----------------|----------------------|----------------------|-------------------------|------------|
| Open / available for field use | `Available` | (tenant-specific, often `UNAVAILABLE` in warehouse) | `UNASSIGNED` | Search filter |
| Assigned to WFM work order | `Reserved` | unchanged | unchanged | `reserveResource` |
| Installed on customer site | `Available` or unchanged | `INSTALLED` | `ASSIGNED` | PATCH on complete |
| Consumed (operational term) | — | `INSTALLED` + service assignment | `ASSIGNED` | PATCH + optional service APIs |
| Cancelled / released | `Available` | unchanged | `UNASSIGNED` | `unreserveResources` |

---

*Document generated from analysis of wfmIntegrated repository and Oracle UIM 8.0 REST API documentation.*
