# WFM → Oracle UIM
## Device Search, Assign, Confirmation & Asset Tracking — UIM API Call Reference

> **Version 2.1** • **Date 2026-06-15** • Oracle UIM 8.0 REST API (v4) • Scope: WFM Mobile, WFM App (UI), WFM Backend
>
> Companion to: `docs/design/uim-device-integration.md`
>
> **Updated to incorporate POC review comments (1–10):** multi-location stock, location-based & bulk reservation, technician confirmation/consumption, inventory update, asset tracking, error/retry, mobile offline, audit, and SLA impact.
>
> **v2.1 adds:** real-time **live tracking** of devices, technicians, and inventory movement during field operations (§16).

---

## 1. Purpose & Scope

This document elaborates the exact list of Oracle UIM REST APIs invoked to **search** for devices, **assign (reserve)** devices to a work order/task, **confirm actual usage**, drive **inventory consumption**, and perform **asset lifecycle tracking**, as initiated from **WFM Mobile** and **WFM App (UI)**. For each user action it shows (a) the WFM Backend endpoint the client calls and (b) the UIM API(s) the backend calls in turn.

**Scope enhancement (POC):** This POC covers the full inventory lifecycle — from **reservation** through **consumption/installation** — plus **asset tracking** in UIM, across **multiple stock locations**.

### 1.1 Inventory Sources & Stock Visibility

Inventory sources supported by the integration:

- **Central Warehouse** — bulk stock holding.
- **Regional Stores** — distributed depots near service areas.
- **Technician Van Stock** — mobile stock carried by the field technician.

The system must provide **stock visibility across all locations** so a technician/dispatcher can see where a part is available before reserving. Each UIM resource is tagged with its stock location (via `Equipment.networkLocation`, a geographic place, or a `resourceCharacteristic` such as `stockLocation`), enabling location-aware search and reservation.

---

## 2. Important Architecture Rule

**WFM Mobile and WFM App never call Oracle UIM directly.** All UIM access is brokered by WFM Backend, which holds the UIM Basic-Auth credentials, enforces business rules, records assignment linkage, and maintains the audit trail. The flow is always two hops:

```
WFM Mobile / WFM App  →  WFM Backend (/api/v1/inventory)  →  Oracle UIM REST (v4)
```

- **WFM Mobile** calls WFM Backend over JWT REST directly.
- **WFM App (UI)** calls WFM Backend through its Next.js BFF proxy (`/api/backend/intservices/...`).

> The "UIM APIs called from Mobile/App" are precisely the UIM APIs WFM Backend invokes on their behalf, listed below per operation.

---

## 3. UIM Base URL & Conventions

**Base URL:**

```
http://<host>:<port>/Inventory/RSOpenAPI/resourceInventoryManagement/v4
```

| Aspect | Value |
|--------|-------|
| Authentication | HTTP Basic (`Authorization: Basic base64(user:password)`) — set by WFM Backend only |
| Search media type | `application/json` |
| Update (PATCH) media type | `application/merge-patch+json` or `application/json-patch+json` |
| Pagination | `limit` (default 200, max 10000), `offset`; total in header `X-TOTAL-COUNT` |
| Filter operators | `.eq` (==), `.gte` (>=), `.lte` (<=), `.regex` |
| `@type` | **Required for optimal search results** |

**Resource `@type` values relevant to "device":** PhysicalDevice, Equipment, LogicalDevice, EquipmentHolder, DeviceInterface, PhysicalPort, PhysicalConnector (any physical resource).

**UIM state fields used by this design:**

- **`resourceStatus`** (reservation flag): `Available`, `Reserved`, `Standby`, `Alarm`, `Suspended`, `Unknown`.
- **`lifecycleState`** (inventory lifecycle): `PLANNED`, `INSTALLED`, `UNAVAILABLE`, `PENDING_INSTALL`, `END_OF_LIFE`, ...
- **`lifecycleSubState`** (assignment): `UNASSIGNED`, `PENDING_ASSIGN`, `ASSIGNED`, `PENDING_UNASSIGN`, ...

---

## 4. OPERATION 1 — Search for a Device

### 4.1 Client action

- **WFM Mobile:** Task Detail → "Add Device" → Device Search screen (type part number, scan serial barcode, or enter UIM resource/part id; optionally choose stock location).
- **WFM App (UI):** Inventory / device picker on order or task detail.

**WFM Backend endpoint both clients call:**

```
GET /api/v1/inventory/devices/search
    ?q=&partNumber=&serialNumber=&resourceId=&type=&location=&availableOnly=true&limit=&offset=
```

### 4.2 UIM APIs invoked by WFM Backend for search

| # | Purpose | Method | UIM Path |
|---|---------|--------|----------|
| S1 | Physical devices by part number/serial (primary) | GET | `/physicalDevice?partNumber=<pn>&resourceStatus=Available&lifecycleSubState=UNASSIGNED` |
| S2 | Equipment by part number/serial | GET | `/equipment?partNumber=<pn>&serialNumber=<sn>&resourceStatus=Available` |
| S3 | Logical devices by part number | GET | `/logicalDevice?partNumber=<pn>&resourceStatus=Available` |
| S4 | Generic search / custom characteristics | GET | `/resource?@type=PhysicalDevice&resourceCharacteristic.partNumber=<pn>&resourceStatus=Available` |
| S5 | Lookup by Part ID (resource id) | GET | `/resource/<id>`  •  `/physicalDevice/<id>` |
| S6 | Location-scoped (multi-location stock) | GET | `/equipment?...&networkLocation=<placeId>`  •  `/resource?...&resourceCharacteristic.stockLocation=VAN-123` |
| S7 | Optional detail expansion | GET | `/resource/<id>?expand=resourceRelationship.PARENT&depth=1` |

> Backend fans out S1–S6 across configured searchable types/locations in parallel, merges results, drops anything whose `resourceStatus` is not `Available`, excludes resources already actively reserved in WFM, and ranks results by nearest stock location (Van → Regional Store → Central Warehouse). If `resourceId` is supplied it uses S5 directly.

### 4.3 Sample UIM search request (part number)

```http
GET /Inventory/RSOpenAPI/resourceInventoryManagement/v4/physicalDevice?partNumber=ONT-3200&resourceStatus=Available&lifecycleSubState=UNASSIGNED&limit=20
Authorization: Basic <base64(user:pass)>
Accept: application/json
```

### 4.4 Sample UIM search response (one item, fields as key = value)

```
id = 4-1650004
@type = PhysicalDevice
name = ONT-GPON     partNumber = ONT-3200     serialNumber = SN123456
vendorName = Nokia   modelNumber = G-010G-A
resourceStatus = Available   lifecycleState = UNAVAILABLE   lifecycleSubState = UNASSIGNED
stockLocation = WAREHOUSE-CENTRAL   (resourceCharacteristic)
```

---

## 5. OPERATION 2 — Assign (Reserve) a Device to a Work Order/Task

### 5.1 Client action

- **WFM Mobile:** Device Search result → "Assign / Reserve" on the open task.
- **WFM App (UI):** Assign device to order/task from device picker.

**WFM Backend endpoint both clients call:**

```
POST /api/v1/inventory/tasks/<taskId>/devices
    body: resourceId, resourceType, partNumber, serialNumber, stockLocation
```

### 5.2 Stock Reservation Scope (Multi-location)

Reservation must support a **source location** so the correct stock is consumed:

- **Warehouse stock reservation** — reserve from Central Warehouse / Regional Store.
- **Technician Van stock reservation** — reserve from the technician's own van stock.
- **Location-based inventory selection** — the client passes (or the backend infers) the stock location.
- **Nearest-stock priority** — when multiple locations have the part, the backend selects the nearest available stock (Van → Regional → Central) unless overridden.

The chosen location is recorded on the reservation (`reservedFor` / `reason` / characteristic) and on the WFM `task_device_assignments` row for traceability.

### 5.3 UIM APIs invoked by WFM Backend for assign

| # | Purpose | Method | UIM Path |
|---|---------|--------|----------|
| A1 | Verify the device is still Available (pre-check, avoids race) | GET | `/resource/<resourceId>` (proceed only if `resourceStatus = Available`) |
| A2 | Reserve the resource under a reservation number (sets `resourceStatus = Reserved`) | POST | `/resourceReservation/<reservationNumber>/reserveResource` |
| A2-alt **(BULK)** | Reserve multiple resources under a single reservation (field reality) | POST | `/resourceReservation` |
| A3 | Confirm the reservation (read-back) | GET | `/resourceReservation/<reservationNumber>`  •  `/resourceReservation/resource/id/<resourceId>` |

> **A2-alt (BULK):** One task often needs several parts (e.g. Fiber cable + ONT device + Connectors). The bulk reservation API must be used for efficiency — one reservation number covers all devices for the task.
>
> On success the backend writes a `task_device_assignments` row (status = `reserved`) per device. Reservation number convention: `WFM-<tenant>-<orderId>-<taskId>`. `reservedForType = Order`, `reservedFor = orderId` tie the device(s) to the work order.

### 5.4 Sample BULK reserve request (multiple parts, fields as key = value)

```http
POST /Inventory/RSOpenAPI/resourceInventoryManagement/v4/resourceReservation
Content-Type: application/json
```

```
reservationNumber = WFM-default-ORD-001-TASK-42
reservationType   = Shortterm   startDate = 2026-06-11   expiryDate = 2026-06-18
reservedForType   = Order       reservedFor = ORD-001
reason            = WFM field assignment (van stock VAN-123) by tech@example.com
resources:
  - resourceId = 4-1650004   @type = PhysicalDevice    (ONT device)
  - resourceId = 4-1650220   @type = Equipment         (Fiber cable drum)
  - resourceId = 4-1650333   @type = PhysicalConnector (SC/APC connectors)
```

### 5.5 Result in UIM (reservation + post-completion consumption)

**On reserve:** device `resourceStatus` flips `Available → Reserved`, so other technicians no longer see it as available in search (S1–S6 filter on `resourceStatus = Available`).

**On task completion (inventory update flow):** the reserved device must transition to **Installed / Consumed**, stock is reduced, and ownership is updated:

- Reserved device transitions to **Installed / Consumed** state.
- Inventory is reduced permanently from the source stock location.
- Device ownership / association is updated to **Customer / Network**.

**UIM Update (per device):**

```http
PATCH /resource/<id>   (application/merge-patch+json)
```

```
lifecycleState    = INSTALLED
lifecycleSubState = ASSIGNED
```

> **Note:** In UIM, "Assigned/Consumed" is the assignment dimension (`lifecycleSubState = ASSIGNED`) while `lifecycleState = INSTALLED` marks the device installed. The reviewer term `resourceStatus = Assigned` maps to `lifecycleSubState = ASSIGNED` (`resourceStatus` enum itself has no "Assigned" value). After install the short-term reservation is cleared via `unreserveResources` so the device is no longer merely "Reserved" but truly consumed.

---

## 6. OPERATION 3 — Technician Confirmation (Usage)

### 6.1 Client action

During task execution the technician **confirms the actual parts used** (which reserved devices were really installed, used quantity for consumables, final serial numbers). This is the trigger that converts a reservation into permanent consumption.

- **WFM Mobile:** Task Detail → Devices section → "Confirm Usage" (per device or bulk).
- **WFM App (UI):** Confirm usage on task/order detail.

**WFM Backend endpoint:**

```
POST /api/v1/inventory/tasks/<taskId>/devices/<assignmentId>/confirm
    body: status = installed|consumed, usedQuantity, serialNumber, customerId, serviceId, location
```

### 6.2 Outcome

- Device status updated to **Consumed / Installed**.
- Inventory **reduced permanently** from the source stock.
- Asset lifecycle updated in UIM (see Operation 4).

### 6.3 UIM APIs invoked by WFM Backend for confirmation/consumption

| # | Purpose | Method | UIM Path |
|---|---------|--------|----------|
| C1 | Mark the device installed/consumed | PATCH | `/physicalDevice/<id>` (or `/equipment/<id>`, `/resource/<id>`) → `lifecycleState = INSTALLED`, `lifecycleSubState = ASSIGNED` |
| C2 | Clear the reservation (consumption, not just hold) | POST | `/resourceReservation/unreserveResources` — body: array of `{ id }` |
| C3 | Reduce consumable stock quantity (non-serialized: cable length, connectors) | PATCH | `/resource/<id>` → `resourceCharacteristic.availableQuantity = <remaining>` |
| C4 | Record customer / service / location association (asset ownership) | PATCH | `/resource/<id>` → `customerId`, `serviceId`, `place` |

> Serialized devices (ONT, router) move by state (`INSTALLED`). Bulk consumables decrement an `availableQuantity` characteristic on the stock resource. Backend updates `task_device_assignments` status = `installed/consumed`, sets `installed_at`, and writes an audit record (who/when/what). This hook also fires automatically on Task/Process completion (see `uim-device-integration.md` §8.1).

---

## 7. OPERATION 4 — Asset Tracking

### 7.1 Purpose (critical for telecom: ONT, Router, Fiber devices)

Track the device lifecycle end-to-end and maintain asset ownership in UIM:

```
Available  →  Reserved  →  Installed  →  Active
```

The system must capture and persist:

- **Customer ID** (who owns/consumes the asset)
- **Location** (geographic place / site of installation)
- **Service association** (which service the device is consumed by)

**UIM linkage is required for asset ownership tracking** — the device resource is related to the customer/service/place entities in UIM.

### 7.2 Lifecycle → UIM state mapping

```
Available  : resourceStatus=Available, lifecycleSubState=UNASSIGNED
Reserved   : resourceStatus=Reserved  (via resourceReservation)
Installed  : lifecycleState=INSTALLED, lifecycleSubState=ASSIGNED
Active     : lifecycleState=INSTALLED + service association (in-service)
```

### 7.3 WFM Backend endpoints

```
GET /api/v1/inventory/assets/<resourceId>            (current asset + ownership)
GET /api/v1/inventory/assets/<resourceId>/history    (lifecycle change history)
```

### 7.4 UIM APIs invoked for asset tracking

| # | Purpose | Method | UIM Path |
|---|---------|--------|----------|
| T1 | Read current asset state + relationships | GET | `/resource/<id>?expand=resourceRelationship.PARENT,resourceRelationship.ASSOCIATES&depth=1` |
| T2 | Set ownership / service / location characteristics | PATCH | `/resource/<id>` → `customerId`, `serviceId`, `place` |
| T3 | Move to Active (in-service) when service is activated | PATCH | `/resource/<id>` → `lifecycleState = INSTALLED` (+ service relationship) |

> Lifecycle history is maintained in WFM (`uim_integration_audit` + `task_device_assignments` timestamps) and corroborated by UIM `resourceVersion`. Asset ownership (customer/service/place) is held in UIM as the system of record.

---

## 8. Supporting APIs (assign workflow)

### 8.1 View devices already assigned to a task

- **Client:** `GET /api/v1/inventory/tasks/<taskId>/devices`
- **UIM (status read):** `GET /resourceReservation/resource/id/<resourceId>`

### 8.2 Unassign / release a device before completion (frees it back to Available)

- **Client:** `DELETE /api/v1/inventory/tasks/<taskId>/devices/<assignmentId>`
- **UIM (unreserve by resource list):** `POST /resourceReservation/unreserveResources` — body: array of `{ id }`
- **UIM (delete whole reservation):** `DELETE /resourceReservation/<reservationNumber>`

> Cancellation auto-release (`lifecycleState` unchanged, `resourceStatus → Available`) is driven by WFM Backend hooks on process/task cancel (`uim-device-integration.md` §8.2).

---

## 9. Consolidated UIM API List

**SEARCH (Operation 1):**

```
1.  GET  /physicalDevice?partNumber=..&resourceStatus=Available
2.  GET  /equipment?partNumber=..&serialNumber=..
3.  GET  /logicalDevice?partNumber=..
4.  GET  /resource?@type=..&resourceCharacteristic.partNumber=..
5.  GET  /resource/<id>                              (lookup by part id)
6.  GET  /equipment?...&networkLocation=<placeId>     (location-scoped)
```

**ASSIGN / RESERVE (Operation 2):**

```
7.  GET  /resource/<id>                              (availability pre-check)
8.  POST /resourceReservation/<rn>/reserveResource    (single)
9.  POST /resourceReservation                         (BULK – multi-device)
10. GET  /resourceReservation/<rn>                    (confirm)
```

**CONFIRMATION / CONSUMPTION (Operation 3):**

```
11. PATCH /physicalDevice/<id>   lifecycleState=INSTALLED, lifecycleSubState=ASSIGNED
12. POST  /resourceReservation/unreserveResources     (clear reservation)
13. PATCH /resource/<id>   resourceCharacteristic.availableQuantity=..  (stock reduce)
```

**ASSET TRACKING (Operation 4):**

```
14. GET   /resource/<id>?expand=resourceRelationship.PARENT,ASSOCIATES&depth=1
15. PATCH /resource/<id>   customerId, serviceId, place  (ownership/association)
```

**RELEASE / UNASSIGN (supporting):**

```
16. POST   /resourceReservation/unreserveResources
17. DELETE /resourceReservation/<rn>
```

---

## 10. End-to-end Sequence (Search → Reserve → Confirm → Asset)

```
WFM Mobile/App    WFM Backend                        Oracle UIM
-------------     --------------------------         --------------------------------
search ------->   GET /inventory/devices/search
                  ------------------------------->   GET /physicalDevice?partNumber=..&location=..
                  <-------------------------------   200 [ Available devices @ locations ]
<-----------      200 merged + nearest-stock ranked

assign ------->   POST /inventory/tasks/<id>/devices
                  ------------------------------->   GET /resource/<id> (Available?)
                  ------------------------------->   POST /resourceReservation (BULK)
                  <-------------------------------   200 Reserved
                  [ INSERT task_device_assignments = reserved + audit ]
<-----------      201 assignment (Reserved)

confirm ----->    POST /inventory/tasks/<id>/devices/<aid>/confirm
                  ------------------------------->   PATCH /physicalDevice/<id> INSTALLED/ASSIGNED
                  ------------------------------->   POST /resourceReservation/unreserveResources
                  ------------------------------->   PATCH /resource/<id> customerId/serviceId/place
                  [ UPDATE assignment = installed/consumed + audit ]
<-----------      200 consumed (asset = Active)
```

---

## 11. Error Handling & Retry

- **Reservation failure → retry:** transient UIM/network failures on reserve are retried with backoff (idempotent on reservation number); persistent failure returns `502` and no assignment row is created.
- **Conflict (already reserved) → re-fetch:** if UIM reports the resource is already `Reserved`, the backend re-fetches the device, removes it from the available list, and prompts the user to pick another unit.
- **Timeout handling:** UIM calls use connect/read timeouts; on timeout the operation is marked pending and a scheduled retry job (sweep of `reserved`/`failed` assignments) re-attempts reserve/install/unreserve.
- **Partial bulk failure:** per-device status is tracked; successfully reserved devices stay reserved, failed ones are reported for retry.

---

## 12. Mobile Offline Handling (WFM Mobile)

- **Offline assignment capture:** the technician can select/scan and capture device assignment while offline; the action is queued locally.
- **Sync on reconnect:** queued assignments/confirmations are replayed to WFM Backend once connectivity returns; the backend then performs the UIM reserve/confirm.
- **Duplicate prevention:** each queued action carries a client-generated idempotency key (and the deterministic reservation number `WFM-<tenant>-<orderId>-<taskId>`) so replays cannot create duplicate reservations.
- **Conflict resolution:** if the device was taken by another technician while offline, sync surfaces a conflict and the technician re-selects from current stock.

---

## 13. Audit & Tracking

- **Who reserved** each device (technician/user id, timestamp, stock location).
- **Usage confirmation** (who confirmed install/consumption, quantity, serials, customer/service).
- **Lifecycle history** of every device state change (Available → Reserved → Installed → Active / released).

> Persisted in WFM (`uim_integration_audit` append-only log + `task_device_assignments` timestamps: `reserved_by`, `reserved_at`, `installed_at`, `released_at`) and correlated with UIM `resourceVersion`. Every UIM request/response is logged with a correlation id for replay and compliance.

---

## 14. SLA Impact

- **Stock unavailable → SLA delay:** if the required part is not available at any location, the task SLA clock reflects a stock-wait state and the scheduled start is deferred.
- **Reservation failure → escalation:** repeated reservation failures (or no nearest stock) trigger an escalation/notification to the dispatcher/lead.
- **Availability feeds scheduling:** inventory availability across locations is an input to task scheduling/auto-assignment so jobs are not dispatched without reservable stock.

---

## 15. Notes & Tenant Validation

- "Open / available" filter in your tenant may combine `resourceStatus = Available` with a specific `lifecycleState`/`lifecycleSubState` (often `UNAVAILABLE` + `UNASSIGNED` for warehouse stock). Validate in the UIM 8.0 sandbox.
- Stock-location modelling (`networkLocation` vs geographic place vs `resourceCharacteristic.stockLocation`) is tenant-specific; confirm before implementation.
- `reservationType` Shortterm vs Longterm and `expiryDate` are tenant policy.
- "Consumed/Installed" maps to `lifecycleState=INSTALLED` + `lifecycleSubState=ASSIGNED`; `resourceStatus` has no "Assigned" value.
- Consumable quantity reduction (cable/connectors) requires a quantity-bearing characteristic or stock resource in UIM; serialized devices move by state.
- `@type` is required for reliable search; always pass it on `/resource` queries.
- All UIM calls use Basic Auth, injected by WFM Backend; credentials never leave the server.
- WFM App (UI) reaches these same backend endpoints via its BFF proxy (`/api/backend/intservices/...`).

### 15.1 Enhancements addressed in v2.0

| Enhancement | Section(s) |
|-------------|-----------|
| Multi-location stock (Central Warehouse, Regional Stores, Technician Van) | §1.1, §4 (S6), §5.2 |
| Location-based + nearest-stock reservation | §5.2 |
| Bulk / multi-device reservation | §5.3 (A2-alt), §5.4 |
| Technician confirmation (usage) | §6 (Operation 3) |
| Inventory consumption / update flow | §5.5, §6.3 |
| Asset lifecycle tracking | §7 (Operation 4) |
| Error / retry handling | §11 |
| Mobile offline support | §12 |
| Audit trail | §13 |
| SLA impact | §14 |

### 15.2 Enhancements added in v2.1

| Enhancement | Section(s) |
|-------------|-----------|
| Live tracking of assigned devices (movement, GPS, status, inventory position) | §16 |

---

## 16. OPERATION 5 — Live Tracking of Assigned Devices

> **FMS → Oracle UIM Live Tracking**

### 16.1 Purpose

This section extends the existing WFM-UIM integration by adding **real-time live tracking** of devices, technicians, and inventory movement during field operations — for devices that are reserved/assigned to order tasks.

### 16.2 Live Tracking Capability

Live tracking enables real-time visibility of **device movement**, **technician activity**, and **inventory status** across warehouse, van stock, and customer locations. It complements the lifecycle states in §7 by tracking the **physical position and in-transit movement** of a device between the discrete lifecycle milestones.

### 16.3 What is Tracked

- **Device movement** — Warehouse → Van → Customer.
- **Technician GPS location** — current position of the field technician.
- **Device assignment status** — which task/order a device is bound to and its current tracking state.
- **Inventory position across locations** — where each tracked unit physically is right now.

### 16.4 Architecture

```
WFM Mobile  →  WFM Backend  →  Tracking Store  →  Oracle UIM (final updates only)
```

- **WFM Mobile** streams location/movement events (GPS, scans, status changes) to WFM Backend.
- **WFM Backend** validates, correlates to the `task_device_assignments` row, and persists to the **Tracking Store** (high-frequency, time-series; not UIM).
- **Tracking Store** holds the live/near-real-time position and event history (e.g. time-series DB / cache); serves live queries to WFM App and Mobile.
- **Oracle UIM** is updated **only on key state transitions** (install / ownership change), never on every GPS ping — keeping UIM as the system of record for inventory state without high-frequency write load.

> **Design rule:** Live, high-frequency tracking data lives in the Tracking Store. UIM receives only milestone updates via `PATCH /resource` (see §16.7). This preserves the §2 architecture rule (Mobile/App never call UIM directly).

### 16.5 WFM Backend APIs

| # | Purpose | Method | Endpoint |
|---|---------|--------|----------|
| L1 | Report a device location / movement event | POST | `/api/v1/devices/{id}/location` |
| L2 | Get a device's tracking timeline / current position | GET | `/api/v1/devices/{id}/tracking` |
| L3 | Get the current stock carried by a technician (van stock) | GET | `/api/v1/technicians/{id}/stock` |
| L4 | Live feed of all tracked devices/technicians (dashboard/map) | GET | `/api/v1/tracking/live` |

**Sample — report a movement event (L1):**

```http
POST /api/v1/devices/4-1650004/location
Content-Type: application/json
```

```
event       = DEVICE_IN_TRANSIT
taskId      = TASK-42        orderId   = ORD-001
technicianId = TECH-7
lat = 12.9716   lng = 77.5946   accuracyM = 8
fromLocation = WAREHOUSE-CENTRAL   toLocation = CUST-SITE-9921
timestamp   = 2026-06-15T14:21:05Z
```

**Sample — device tracking response (L2):**

```
deviceId = 4-1650004   partNumber = ONT-3200   serialNumber = SN123456
assignmentStatus = reserved   currentState = DEVICE_IN_TRANSIT
currentLocation = { lat: 12.9716, lng: 77.5946 }   technicianId = TECH-7
lastUpdated = 2026-06-15T14:21:05Z
timeline = [ DEVICE_RESERVED, DEVICE_LOADED_TO_VAN, DEVICE_IN_TRANSIT ]
```

### 16.6 Event Model

Key tracking events (recorded in the Tracking Store; a subset triggers UIM updates):

| Event | Meaning | Triggers UIM update? |
|-------|---------|----------------------|
| `DEVICE_RESERVED` | Device reserved against a task (mirrors §5 reserve) | No (reservation already done in UIM at §5) |
| `DEVICE_LOADED_TO_VAN` | Device picked from warehouse/store onto technician van | No |
| `DEVICE_IN_TRANSIT` | Device moving toward the customer site | No |
| `DEVICE_ON_SITE` | Device arrived at the customer location | No |
| `DEVICE_INSTALLED` | Device installed/consumed at site | **Yes** — `PATCH /resource` install + ownership |
| `DEVICE_RELEASED` | Device returned/unreserved (not used) | **Yes** — unreserve → back to Available |

```
DEVICE_RESERVED → DEVICE_LOADED_TO_VAN → DEVICE_IN_TRANSIT → DEVICE_ON_SITE → DEVICE_INSTALLED
                                                                      └────────→ DEVICE_RELEASED
```

### 16.7 UIM Integration (milestone updates only)

UIM updates occur **only on key state transitions** such as install or ownership change, using the `PATCH /resource` APIs already defined in this document. High-frequency GPS/movement events do **not** hit UIM.

| Tracking event | UIM call | Cross-reference |
|----------------|----------|-----------------|
| `DEVICE_INSTALLED` | `PATCH /resource/<id>` → `lifecycleState = INSTALLED`, `lifecycleSubState = ASSIGNED` | §6.3 (C1), §5.5 |
| `DEVICE_INSTALLED` (ownership) | `PATCH /resource/<id>` → `customerId`, `serviceId`, `place` | §6.3 (C4), §7.4 (T2) |
| `DEVICE_RELEASED` | `POST /resourceReservation/unreserveResources` (back to `Available`) | §8.2 |

> Intermediate events (`DEVICE_LOADED_TO_VAN`, `DEVICE_IN_TRANSIT`, `DEVICE_ON_SITE`) update only the Tracking Store and the WFM `task_device_assignments` row; they are surfaced to UIM lazily/optionally as `resourceCharacteristic` (e.g. `currentLocation`) if the tenant requires it.

### 16.8 Benefits

- **Real-time visibility** — see device movement and technician location live on a map/dashboard (L4).
- **Improved SLA adherence** — in-transit/on-site events feed SLA tracking (ties into §14).
- **Asset traceability** — full movement timeline per device (Warehouse → Van → Customer), correlated with the §13 audit trail.
- **Loss prevention** — detect devices that left the warehouse but were never installed or released.

---

*Reference: Oracle UIM 8.0 REST API — Resource and Resource Reservation endpoints. See `uim-device-integration.md` section 17 for full URLs.*
