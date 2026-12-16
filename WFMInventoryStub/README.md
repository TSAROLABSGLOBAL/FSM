# WFMInventoryStub

A lightweight **stand-in for the Oracle UIM 8.0 Resource Inventory Management REST API (v4)**.
It implements the exact subset of UIM endpoints that **WFM Backend** calls for the FSM/WFM
device integration, so the WFM stack can be developed and tested end-to-end without a live
Oracle UIM environment.

> Source of truth for the API surface: [`docs/design/UIM-Device-Search-Assign-API.md`](../docs/design/UIM-Device-Search-Assign-API.md)
> and [`docs/design/uim-device-integration.md`](../docs/design/uim-device-integration.md).

- **Spring Boot 3.5 / Java 25 / Gradle** (matches `WFMBackend`).
- **In-memory H2 database** by default; **configurable to any JDBC database** (e.g. PostgreSQL) via the `postgres` Spring profile.
- **Seeded sample inventory** across multiple stock locations so the full flow works out of the box.
- **Postman collection** under [`postman/`](postman).
- **Swagger UI** at `/swagger-ui.html`.

---

## 1. UIM APIs implemented (required for FSM/WFM integration)

Base path (configurable via `uim.api.base-path`):

```
/Inventory/RSOpenAPI/resourceInventoryManagement/v4
```

| Operation | UIM ref | Method & path |
|-----------|---------|---------------|
| **Search** physical devices | S1 | `GET /physicalDevice` |
| Search equipment (+ location) | S2 / S6 | `GET /equipment` |
| Search logical devices | S3 | `GET /logicalDevice` |
| Generic search by `@type` / characteristic | S4 | `GET /resource` |
| Lookup by id | S5 | `GET /resource/{id}`, `GET /physicalDevice/{id}`, `GET /equipment/{id}`, `GET /logicalDevice/{id}` |
| **Assign**: availability pre-check | A1 | `GET /resource/{id}` |
| Reserve single resource | A2 | `POST /resourceReservation/{reservationNumber}/reserveResource` |
| Bulk reserve (multi-device) | A2-alt | `POST /resourceReservation` |
| Confirm reservation (read-back) | A3 | `GET /resourceReservation/{reservationNumber}` |
| **Install**: Reserved → Installed | — | `POST /resourceReservation/{reservationNumber}/installResource` |
| **Uninstall**: Installed → Reserved | — | `POST /resourceReservation/{reservationNumber}/uninstallResource` |
| **Confirm/Consume**: mark installed | C1 | `PATCH /physicalDevice/{id}` (and `/equipment/{id}`, `/logicalDevice/{id}`) |
| Clear reservation | C2 | `POST /resourceReservation/unreserveResources` |
| Reduce consumable stock | C3 | `PATCH /resource/{id}` (`availableQuantity`) |
| Record ownership | C4 | `PATCH /resource/{id}` (`customerId`, `serviceId`, `place`) |
| **Asset tracking**: read state | T1 | `GET /resource/{id}?expand=...&depth=1` |
| Set ownership / move to Active | T2 / T3 | `PATCH /resource/{id}` |
| **Release/supporting**: reservation by resource | §8.1 | `GET /resourceReservation/resource/id/{resourceId}` |
| Unreserve list | §8.2 | `POST /resourceReservation/unreserveResources` |
| Delete whole reservation | §8.2 | `DELETE /resourceReservation/{reservationNumber}` |
| **Faulty-device replacement** | — | `GET /resource/installed`, `POST /resource/{id}/reportFault`, `/clearFault`, `/replace`, `/disposition`, `GET /resource/{id}/faultHistory` — see [§1a](#1a-faulty-device-replacement-workflow) |

> **Out of scope:** Live tracking endpoints (§16 `L1`–`L4`) are **WFM Backend** APIs backed by a
> Tracking Store, not Oracle UIM APIs, so they are not part of this UIM stub.

The two orthogonal UIM state dimensions are modelled on each resource:
`resourceStatus` (Available/Reserved/Installed/Alarm/Suspended/...), `lifecycleState`
(INSTALLED/UNAVAILABLE/FAULTY/...) and `lifecycleSubState` (UNASSIGNED/ASSIGNED/...).

---

## 1a. Faulty-device replacement workflow

Swapping a broken CPE at a customer premise:

**Search device → Report fault → Find replacement → Replace → Update lifecycle → Record disposition**

| Step | Method & path |
|------|---------------|
| **Search** the installed device | `GET /resource/installed` |
| **Report** the fault | `POST /resource/{id}/reportFault` |
| **Find** a matching spare | `GET /resource`, `GET /physicalDevice`, `GET /equipment` (see filters below) |
| **Replace** it | `POST /resource/{id}/replace` |
| **Update** the lifecycle or fault | `PATCH /resource/{id}`, `PATCH /physicalDevice/{id}`, `PATCH /equipment/{id}`, `PATCH /logicalDevice/{id}` |
| **Record** the RMA / disposition | `POST /resource/{id}/disposition` |
| Fault fixed in place (no swap) | `POST /resource/{id}/clearFault` |
| Read the audit trail | `GET /resource/{id}/faultHistory` |

### Device search filters

`GET /resource/installed` returns devices in service (`resourceStatus=Installed` or
`lifecycleState=INSTALLED`) — pass `installedOnly=false` to run the same filters across all states.
`GET /resource` takes the same filter set (without `installedOnly`), so one filter vocabulary covers
both "find the customer's device" and "find a spare". The existing typed searches keep their
parameters and gained the new ones: `GET /physicalDevice` also accepts `macId`, `assetTag`,
`manufacturer`, `modelNumber`, `category` and `faultStatus`; `GET /equipment` accepts `assetTag`,
`manufacturer`, `modelNumber` and `faultStatus`; `GET /logicalDevice` accepts `faultStatus`.

| Filter | Matching |
|--------|----------|
| `serialNumber`, `partNumber`, `assetTag` | exact, case-insensitive |
| `macId` | exact, separators ignored (`00:11:22…` = `00-11-22…` = `001122…`) |
| `manufacturer`, `modelNumber` | substring (make/model lookup) |
| `category`, `equipmentType`, `@type` | exact |
| `networkLocation`, `place`, `resourceCharacteristic.stockLocation`, `city` | exact (`city` resolves through the device's place) |
| `lifecycleState`, `lifecycleSubState`, `resourceStatus` | exact |
| `faultStatus` | `FAULTY` or `NONE` (a device that never faulted counts as `NONE`) |
| `customerId`, `serviceId` | exact |
| `q` | free text over id, part number, serial, name, make/model, IP, MAC, asset tag |
| `limit`, `offset` | pagination; full match count in `X-TOTAL-COUNT` |

### Lifecycle states

`PLANNED → PENDING_INSTALL → INSTALLED → FAULTY → PENDING_RETURN → RETURNED | IN_REPAIR → REPAIRED | SCRAPPED`
(plus `UNAVAILABLE` for warehouse stock and `END_OF_LIFE`).

`SCRAPPED` and `END_OF_LIFE` are **terminal**: any move out of them returns `409`. Unknown,
tenant-specific states are still accepted by `PATCH` so existing integrations keep working.

### State changes applied by each endpoint

| Endpoint | Effect |
|----------|--------|
| `reportFault` | `faultStatus=FAULTY`, `lifecycleState=FAULTY`, fault code/severity/description/ticket stored, `faultCount` incremented. An installed device keeps `resourceStatus=Installed`; faulty **stock** flips `Available → Alarm` so it cannot be reserved. |
| `PATCH` (fault) | Same `resourceStatus` derivation when `faultStatus` changes: `Available → Alarm` on `FAULTY`, `Alarm → Available` on `NONE`. An in-service device stays `Installed`. Other patched fields (lifecycle, ownership, characteristics) are applied as before. `lifecycleState` is not forced. |
| `clearFault` | `faultStatus=NONE`, `lifecycleState` back to `INSTALLED` (in service) or `UNAVAILABLE` (stock), `Alarm → Available`. The last fault code is kept for history. |
| `replace` | Replacement → `Installed` / `INSTALLED` / `ASSIGNED`, inheriting `customerId`, `serviceId`, `place`, `networkLocation` (`transferOwnership=false` to skip). Faulty device → `Suspended` / `PENDING_RETURN`, ownership cleared. Both sides linked via `replacedByResourceId` / `replacesResourceId`. |
| `disposition` | `RMA`, `RETURN_TO_VENDOR` → `RETURNED`; `REPAIR` → `IN_REPAIR`; `SCRAP` → `SCRAPPED`; `RESTOCK` → `UNAVAILABLE` + `Available` with the fault cleared. Captures `rmaNumber`, `vendor`, `carrier`, `trackingNumber`, `location`, `notes`. Status defaults to `COMPLETED` for `SCRAP`/`RESTOCK`, `IN_TRANSIT` when a `trackingNumber` is given, else `PENDING`. |

### Validation and errors

Errors carry the reason in the `message` field of the response body; body validation failures also
list the offending fields under `fieldErrors`.

| Status | Raised when |
|--------|-------------|
| `400` | `faultCode` missing on `reportFault` or when a PATCH first sets `faultStatus=FAULTY`; unknown `severity` / `faultSeverity`; unknown `faultStatus`; `replacementResourceId` missing or equal to `{id}`; replacing a device with no open fault and no `reason`; unknown disposition `action`/`status`; `rmaNumber` missing on an `RMA`; patching replacement/disposition fields that those endpoints own |
| `404` | unknown resource, or unknown `replacementResourceId` |
| `409` | fault already open; no fault to clear; device already replaced; spare not `Available`/`Reserved`, itself faulty, already used as a replacement, or a different `@type`/`category`; disposition while the device is still in service; any move out of a terminal lifecycle state; PATCH marking a terminal lifecycle state faulty |

The response adds three objects to a resource, omitted entirely for devices that never faulted, so
existing payloads are unchanged: `fault`, `replacement` and `disposition`. `assetTag` is a new
top-level field.

### Fault history

`GET /resource/{id}/faultHistory` returns the current fault, replacement link and disposition plus
the event timeline (newest first): `FAULT_REPORTED`, `FAULT_CLEARED`, `REPLACED`,
`REPLACEMENT_INSTALLED`, `DISPOSITION_RECORDED` and `LIFECYCLE_CHANGED` (written whenever
a PATCH changes `lifecycleState`, source `F4/PATCH` — pass `actor` to attribute it). A PATCH
that changes `faultStatus` also writes `FAULT_REPORTED` or `FAULT_CLEARED` with source `PATCH`.

---

## 2. Run it

From this directory:

```bash
# Windows
./gradlew.bat bootRun

# macOS/Linux
./gradlew bootRun
```

Defaults to `http://localhost:7001` (override with `SERVER_PORT`).

- Swagger UI: <http://localhost:7001/swagger-ui.html> (the root URL `/` redirects here)
- OpenAPI spec (JSON): <http://localhost:7001/v3/api-docs>
- H2 console: <http://localhost:7001/h2-console> (JDBC URL `jdbc:h2:mem:wfminventory`, user `sa`, no password)
- Health: <http://localhost:7001/actuator/health>

Build a runnable jar:

```bash
./gradlew bootJar
java -jar build/libs/wfm-inventory-stub.jar
```

Run the tests (MockMvc against a throwaway in-memory database — never touches the configured
PostgreSQL instance):

```bash
./gradlew test
```

---

## 3. Configurable database (H2 → PostgreSQL, etc.)

The app ships with two Spring profiles in `application.yml`:

| Profile | Database | Notes |
|---------|----------|-------|
| `h2` (default) | In-memory H2 | `ddl-auto=create-drop`, reseeded on every start |
| `postgres` | PostgreSQL (or any JDBC DB) | reads `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` |

Switch to PostgreSQL:

```bash
# env vars (defaults shown)
set SPRING_PROFILES_ACTIVE=postgres
set DB_URL=jdbc:postgresql://localhost:5432/wfminventory
set DB_USERNAME=wfm
set DB_PASSWORD=wfm
./gradlew.bat bootRun
```

To target a **different database engine**, add its JDBC driver to `build.gradle.kts`,
create a matching `application-<profile>.yml` (or reuse the `postgres` profile env vars),
and set the appropriate `spring.jpa.database-platform` dialect. No code changes are required —
persistence uses standard Spring Data JPA.

---

## 4. Sample data

On first start (when the DB is empty) `DataSeeder` loads a representative inventory across
Central Warehouse, Regional Stores and Technician Van stock. Disable with `UIM_SEED_ENABLED=false`.

| Resource id | @type | Part / Serial | Stock location | Status |
|-------------|-------|---------------|----------------|--------|
| `4-1650004` | PhysicalDevice | ONT-3200 / SN123456 | WAREHOUSE-CENTRAL | Available |
| `4-1650005` | PhysicalDevice | ONT-3200 / SN123457 | VAN-123 | Available |
| `4-1650006` | PhysicalDevice | RTR-9000 / SN778899 | REGIONAL-STORE-EAST | Available |
| `4-1650007` | PhysicalDevice | ONT-3200 / SN123458 | REGIONAL-STORE-WEST | Available |
| `4-1650220` | Equipment | FBR-CABLE-100 (qty 1000) | WAREHOUSE-CENTRAL | Available |
| `4-1650333` | PhysicalConnector | CONN-SCAPC (qty 500) | VAN-123 | Available |
| `4-1650400` | LogicalDevice | LD-VLAN-200 | WAREHOUSE-CENTRAL | Available |
| `4-1650500` | PhysicalDevice | ONT-3200 / SN555000 | WAREHOUSE-CENTRAL | **Reserved** (demonstrates 409) |
| `4-1650008` | PhysicalDevice | ONT-3200 / **41444** | VAN-123 | **Reserved** for **WFM-FIBR-2025-0008** (AI Vision M1 demo) |

Every serialized resource also carries a deterministic `assetTag` (`AST-<id without separators>`,
e.g. `AST-41650004`), searchable via `assetTag=`.

**AI Vision demo reservation:** `WFM-default-WFM-FIBR-2025-0008-feasibility-step-3` → device `4-1650008` (serial `41444`, matches sample label photo).

### Faulty-device replacement demo inventory

Seeded id-by-id, so it also appears in a database that already holds the base inventory (existing
rows are never modified). Three customer premises are added as places: `PLACE-CUST-CHI-101`
(Chicago), `PLACE-CUST-CHI-102` (Chicago) and `PLACE-CUST-NYC-201` (Brooklyn).

| Resource id | Serial | State | Role in the demo |
|-------------|--------|-------|------------------|
| `4-1650910` | SN910001 | Installed, healthy | Search target for `GET /resource/installed` |
| `4-1650911` | SN910002 | Installed, **FAULTY** (`ONT-LOS`, CRITICAL, `TT-5001`) | Ready to replace |
| `4-1650912` | SN910003 | Installed router, **FAULTY** (`RTR-PWR-FAIL`, MAJOR) | `clearFault` demo (fixed in place) |
| `4-1650913` | SN910004 | Suspended, `RETURNED`, RMA `RMA-2026-0091` in transit | Completed swap + disposition, 3 history events |
| `4-1650914` | SN910005 | Installed | The ONT that took over from `4-1650913` |
| `4-1650920` | SN920001 | Available, VAN-123 | Matching ONT spare (technician van) |
| `4-1650921` | SN920002 | Available, WAREHOUSE-CENTRAL | Matching ONT spare (warehouse) |
| `4-1650922` | SN920003 | Available, VAN-123 | Matching router spare |
| `4-1650923` | SN920004 | Available, REGIONAL-STORE-EAST | Matching ONT spare (regional store) |
| `4-1650930` | SN910006 | **SCRAPPED** (terminal) | Demonstrates the `409` terminal-state guard |
| `4-1650940` | SN910007 | Installed, **FAULTY** (`ONT-HW-DEGRADE`, MAJOR) | Open fault plus a cleared earlier episode (`ONT-NO-SYNC`, `TT-4701`) |

---

## 5. Postman

Import both files from [`postman/`](postman):

- `WFM-Inventory-Stub.postman_collection.json`
- `WFM-Inventory-Stub-Local.postman_environment.json`

The collection mirrors the design operations (Search → Reserve → Confirm → Asset → Release), plus a
**6. Faulty Device Replacement** folder that runs the replacement flow end to end (`R1`–`R9`),
and includes test assertions. Run the whole collection top-to-bottom against the seeded data
(or via Newman: `newman run postman/WFM-Inventory-Stub.postman_collection.json -e postman/WFM-Inventory-Stub-Local.postman_environment.json`).

---

## 6. Quick smoke test (curl)

```bash
BASE=http://localhost:7001/Inventory/RSOpenAPI/resourceInventoryManagement/v4

# Search available ONT devices
curl "$BASE/physicalDevice?partNumber=ONT-3200&resourceStatus=Available"

# Bulk reserve for a task
curl -X POST "$BASE/resourceReservation" -H "Content-Type: application/json" -d '{
  "reservationNumber": "WFM-default-ORD-001-TASK-42",
  "reservedForType": "Order", "reservedFor": "ORD-001",
  "resources": [ { "resourceId": "4-1650004", "@type": "PhysicalDevice" } ]
}'

# Install (Reserved → Installed) under the reservation
curl -X POST "$BASE/resourceReservation/WFM-default-ORD-001-TASK-42/installResource" \
  -H "Content-Type: application/json" \
  -d '{ "resourceId": "4-1650004" }'

# Uninstall (Installed → Reserved) rollback
curl -X POST "$BASE/resourceReservation/WFM-default-ORD-001-TASK-42/uninstallResource" \
  -H "Content-Type: application/json" \
  -d '{ "resourceId": "4-1650004" }'

# Confirm install (alternate C1 PATCH path)
curl -X PATCH "$BASE/physicalDevice/4-1650004" \
  -H "Content-Type: application/merge-patch+json" \
  -d '{ "lifecycleState": "INSTALLED", "lifecycleSubState": "ASSIGNED" }'

# Release
curl -X POST "$BASE/resourceReservation/unreserveResources" \
  -H "Content-Type: application/json" -d '[ { "id": "4-1650004" } ]'
```

## 7. Faulty-device replacement smoke test (curl)

```bash
BASE=http://localhost:7001/Inventory/RSOpenAPI/resourceInventoryManagement/v4

# 1. Find the customer's in-service device (serial, MAC or asset tag all work)
curl "$BASE/resource/installed?serialNumber=SN910001"
curl "$BASE/resource/installed?macId=00-11-22-33-49-10"
curl "$BASE/resource/installed?assetTag=AST-41650910"

# 2. Report the fault
curl -X POST "$BASE/resource/4-1650910/reportFault" -H "Content-Type: application/json" -d '{
  "faultCode": "ONT-LOS", "severity": "CRITICAL",
  "description": "No downstream light on the PON port",
  "reportedBy": "tech-001", "ticketId": "TT-9001",
  "workOrderId": "WFM-FIBR-2026-0099", "taskId": "equipment-replacement-step-1"
}'

# 3. Find a healthy same-model spare on the van
curl "$BASE/resource?@type=PhysicalDevice&partNumber=ONT-3200&resourceStatus=Available\
&faultStatus=NONE&resourceCharacteristic.stockLocation=VAN-123"

# 4. Replace it — the spare goes live, the faulty unit is recovered
curl -X POST "$BASE/resource/4-1650910/replace" -H "Content-Type: application/json" -d '{
  "replacementResourceId": "4-1650920",
  "reason": "ONT loss of signal, hardware fault",
  "performedBy": "tech-001", "workOrderId": "WFM-FIBR-2026-0099",
  "taskId": "equipment-replacement-step-2", "recoveredToLocation": "VAN-123"
}'

# 5. Update the recovered unit's lifecycle on its way back
curl -X PATCH "$BASE/resource/4-1650910" \
  -H "Content-Type: application/merge-patch+json" \
  -d '{ "lifecycleState": "IN_REPAIR", "actor": "warehouse-ops" }'

# 6. Record the RMA
curl -X POST "$BASE/resource/4-1650910/disposition" -H "Content-Type: application/json" -d '{
  "action": "RMA", "rmaNumber": "RMA-2026-0777", "vendor": "Nokia",
  "carrier": "UPS", "trackingNumber": "1Z999AA10123456785",
  "location": "WAREHOUSE-CENTRAL", "performedBy": "warehouse-ops"
}'

# 7. Read the audit trail
curl "$BASE/resource/4-1650910/faultHistory"
```

---

## 8. Material Inventory

Available material quantities, searched and reserved on their own tables. Schema is
`db/migration/V2__material_inventory.sql`. On startup that script drops the retired roof-leak
`inv_*` tables when they are still present, then creates `mi_material`, `mi_reservation`, and
`mi_reservation_line`. The catalog in `MaterialCatalog` is inserted for any material id that is
not already stored. A later startup does not reset a quantity that reserve or unreserve changed.
Device `uim_*` rows are not used.

Prefix (under the same host, default port **7001**):

```
/Inventory/RSOpenAPI/resourceInventoryManagement/v4/material-stock
```

Swagger tag: **Material Inventory**.

| Operation | Method & path |
|-----------|---------------|
| Search available materials | `GET /materials?materialId=&materialName=` |
| Reserve | `POST /reservations` |
| Unreserve | `POST /reservations/{reservationId}/unreserve` |
| Confirm (reserved → consumed) | `POST /reservations/{reservationId}/confirm` |
| Release (consumed → reserved) | `POST /reservations/{reservationId}/release` |

Search returns every stored attribute for materials whose available quantity is greater than zero.
`materialId` and `materialName` are optional, case-insensitive, partial filters. When both are set,
a row must match both.

Reserve accepts one or more materials. Send `reservationId` to keep that id; omit it and the stub
generates an `RSV-` id. The reserved quantity is stored on `mi_reservation_line` and subtracted from
`mi_material.quantity`. A line above the available quantity is HTTP 409 `INSUFFICIENT_QUANTITY` and
the whole request is rolled back.

Unreserve adds the released quantity back onto `mi_material.quantity`. Only quantity still in
reserved status can be unreserved. Confirm moves that quantity from reserved to consumed and leaves
available quantity reduced. Release moves consumed quantity back to reserved and does not change
available quantity.

Request and response examples: [`samples/material-inventory.md`](samples/material-inventory.md).
