# Inventory Management Integration — Roof Leak Repair FSM POC

> **Version:** 1.0
> **Date:** 2026-10-08
> **Status:** Proposed design (not implemented)
> **Workflow source:** Roof Leak Repair – End-to-End Flow (FSM)
> **Scope:** Consumable materials for the roof-leak POC (shingles, sealant, flashing, underlayment)

FSM/WFM owns the work order and the workflow. The Inventory Service owns stock quantities and stock movements. For this POC the Inventory Service is also the stock system of record. Oracle UIM stays the system of record for serialized devices only. Using UIM for consumable materials requires API confirmation listed in [§3.4](#34-oracle-uim--role-and-open-questions).

This design is separate from the existing device path (`InventoryClient`, `asset_reservations`, `WFMInventoryStub` resource reservation). That path tracks one serial at a time (reserve → install → return). Roof materials are quantity balances at a location. The two paths share the same adapter style. They do not share tables or UIM lifecycle states.

---

## 1. Overview and Objectives

A roof-leak job cannot be scheduled for repair until the parts on the inspection are known to be available, held for that job, and issued to the technician. After the repair, used quantities must be consumed and unused quantities returned before the work order can close. That is the inventory slice of the workflow diagram:

| Diagram step | Inventory action |
|---|---|
| 4. Technician — inspection | Create material requirement (shingles, sealant, flashing, …) |
| 5. System — estimation | Check availability; reserve from warehouse or vehicle, or raise a purchase request |
| 6. Dispatcher — repair scheduling | Confirm material issue / pickup |
| 7. Technician — repair | Collect materials; record usage (scan or manual) |
| 10. System — closure | Reconcile used vs returned; update stock; then complete the work order |

### Objectives

1. Stop a repair from being scheduled when the required materials are not held for that work order.
2. Track the same part in three places: central warehouse, regional store, and technician vehicle.
3. Record what was issued, what was used on the roof, and what came back.
4. Keep WFM workflow state and inventory balances from drifting when a stock call fails.
5. Demo the path with a small seeded catalog. Do not build procurement, barcode hardware, or a second inventory product.

### What success looks like in the POC

A dispatcher can see “materials ready” only after a reservation exists. A technician can confirm usage on the repair task. Closure is blocked until issued quantity equals consumed plus returned. Stock on hand at the source location drops by the consumed amount, and unused stock is back at a location.

---

## 2. Scope and Requirements

### 2.1 In scope (POC)

| Area | Requirement |
|---|---|
| Locations | One central warehouse, one regional store, one technician vehicle. Each location has a type: `WAREHOUSE`, `STORE`, or `VEHICLE`. |
| Catalog | Four consumable materials, seeded. Quantity and unit of measure. No serial number. |
| Demand | Technician (or dispatcher) creates a material requirement on the inspection work order: part, quantity, unit. |
| Availability | Check on-hand minus already reserved, across locations. Prefer the assigned technician’s vehicle, then the regional store, then the central warehouse. |
| Reservation | Hold quantity for one work order. Hold reduces available quantity. It does not reduce on-hand. |
| Shortage | If no location can cover the line, create a purchase-request stub and block repair scheduling. A demo action “receive stock” increases on-hand so the check can pass. No purchase orders, vendors, or receiving documents. |
| Issue / pickup | Dispatcher confirms issue. Quantity moves from the reserved location into the technician vehicle (or is marked issued-to-job if it was already on the vehicle). |
| Usage | Technician confirms consumed quantity per line (manual entry in the POC). Scan is a future input for the same API. |
| Return | Unused quantity (issued − consumed) is returned to the vehicle or the regional store. |
| Closure gate | Work-order closure runs reconciliation. Every issued line must be fully consumed or returned. |
| Cancellation | Customer rejection, work-order cancel, or an explicit cancel releases the reservation if stock has not been issued. |

### 2.2 Out of scope (future)

- Multi-warehouse optimization, van-stock min/max, and automatic replenishment.
- Barcode or QR scanning, lot and expiry, and kitting.
- Live pricing on the estimate. The POC estimate can store a seeded unit cost. It does not call a price book.
- Real procurement (purchase order, supplier, goods receipt). The POC only records “short” and a manual receive.
- Rework that automatically diffs a new bill of materials. Rework may add another requirement; delta logic is future.
- Oracle UIM as the quantity system of record (see §3.4).
- Changing the existing serialized-device assign / install / fault-return flow.

### 2.3 Actors

| Actor | Inventory responsibility |
|---|---|
| Customer | Approves the estimate that includes parts. Does not touch stock. |
| Dispatcher | Confirms issue/pickup. Sees shortage and materials-ready. |
| Technician | Creates the requirement at inspection. Collects materials. Confirms usage. Returns leftovers. |
| QA / supervisor | Does not adjust stock. A failed QA creates rework; it does not auto-reverse consumption. |
| System (WFM) | Gates scheduling and closure. Calls the Inventory Service. Retries failed updates. |

---

## 3. System Architecture

### 3.1 Context

```mermaid
flowchart LR
  subgraph clients
    App[WFMApp dispatcher]
    Mobile[WFMMobile technician]
  end

  subgraph wfm [WFMBackend FSM]
    WO[Work orders and tasks]
    Mat[Material orchestration]
  end

  subgraph inv [Inventory Service]
    Stock[Balances reservations issues consumption returns]
  end

  subgraph future [Future system of record]
    UIM[Oracle UIM serialized assets]
    ERP[ERP or procurement]
  end

  App --> WO
  Mobile --> WO
  WO --> Mat
  Mat -->|stock operations| Stock
  Stock -.->|not in POC| ERP
  WO -.->|existing device path only| UIM
```

| System | Owns | Does not own |
|---|---|---|
| WFMBackend | Work order, inspection and repair tasks, estimate approval, scheduling, QA, closure. Material **requirement** and the link to reservation / issue ids. | On-hand quantity. |
| Inventory Service | Locations, catalog, balances, reservations, issues, consumption, returns. | Whether the customer approved the estimate, or whether QA passed. |
| Oracle UIM | Serialized device lifecycle, on the existing device integration. | Consumable quantity for this POC. |
| ERP (future) | Purchase orders and financial inventory. | — |

Mobile and WFMApp call WFM only. They never call the Inventory Service or UIM directly.

### 3.2 POC deployment

Follow the existing adapter pattern (`InventoryClient` → stub or UIM).

| Piece | POC choice |
|---|---|
| Inventory Service | New material API on `WFMInventoryStub` (separate resources from `/physicalDevice` and `/resourceReservation`). In-memory or its own tables. Seeded with the demo catalog and three locations. |
| WFM adapter | New `MaterialInventoryClient` next to `InventoryClient`. Configured with `wfm.integration.material-inventory.base-url`. A no-op implementation keeps the roof flow runnable when the stub is off; scheduling then cannot reach “materials ready”. |
| WFM tables | Material requirement and sync status only. See §7. |
| Auth | WFM validates the user JWT. The stub is trusted on the internal network, same as today’s inventory stub. |

**Assumption:** one Inventory Service instance is enough for the demo. No multi-tenant stock partitions beyond a `tenantId` field on each request.

### 3.3 Component responsibilities

| Component | Responsibility |
|---|---|
| `MaterialRequirementService` (WFM) | Create and list requirements on the inspection task. Reject duplicates for the same work order + part. |
| `MaterialOrchestrationService` (WFM) | Availability, reserve, cancel, issue, consume, return, reconcile. Enforces workflow gates. |
| `MaterialInventoryClient` (WFM) | HTTP calls to the Inventory Service. Maps transport failures to a retryable sync error. |
| Inventory Service | All quantity math. Idempotent writes. Returns business errors (`INSUFFICIENT_STOCK`, and so on). |
| Closure hook (WFM) | Before work-order complete: reconciliation must be `BALANCED`. |
| Scheduling hook (WFM) | Repair appointment is allowed only when every requirement is `RESERVED` or `ISSUED`. |

### 3.4 Oracle UIM — role and open questions

UIM 8.0 Resource Inventory Management (v4), already used for devices, models a **resource** with `resourceStatus` (`Available`, `Reserved`, …) and `lifecycleState` (`INSTALLED`, `PLANNED`, …). Reservation is per resource id (`POST /resourceReservation/{reservationNumber}/reserveResource`). There is no `CONSUMED` lifecycle value. “Used” for a device is `lifecycleState = INSTALLED`.

That model fits a serialized vent or sensor installed on a roof. It does not fit “12 bundles of shingles, 4 already reserved for another job, 3 on the van.”

| Question | Why it matters | POC decision until confirmed |
|---|---|---|
| Are consumables a UIM resource specification with a quantity characteristic, or only serialized equipment? | Determines whether any UIM call exists on this flow. | No UIM calls for materials. |
| Can one reservation hold a **quantity** of a part, or only a list of resource ids? | Current client reserves one `externalResourceId`. | Inventory Service holds quantity. |
| Which UIM Place types represent warehouse, store, and vehicle? | Stub `Place` is a GeographicSite for devices. | Inventory Service locations, not UIM Place. |
| What API decrements on-hand when material is consumed? | `installResource` sets a device to installed. It does not decrement a balance. | `POST /consumptions` on the Inventory Service. |
| Is there a supported unreserve of a **partial** quantity? | Returns are partial (issued − used). | Inventory Service return API. |
| Basic auth, base URL, and API version for a future UIM material spec? | Needed only if UIM becomes the quantity system of record. | Unchanged from device integration: HTTP Basic, `/Inventory/RSOpenAPI/resourceInventoryManagement/v4`. Confirm with the UIM design team before any material mapping. |

If a later phase maps materials onto UIM, WFM still calls only the Inventory Service. The Inventory Service would translate quantity operations into whatever UIM (or ERP) APIs are confirmed. WFM orchestration does not change.

---

## 4. Inventory Lifecycle

Quantities at a location:

```text
onHand  = physical stock
reserved = held for work orders, still physically here
available = onHand - reserved
issuedToJobs = quantity that has left this location for open jobs
```

A reservation does not change `onHand`. Issue moves `onHand` from the source to the vehicle (or marks van stock as issued-to-job). Consumption reduces vehicle `onHand` and does not return it. A return moves unused quantity back onto a location’s `onHand`.

```mermaid
stateDiagram-v2
  [*] --> Draft: inspection creates requirement
  Draft --> Reserved: availability ok and reserve succeeds
  Draft --> Short: nothing to reserve
  Short --> Reserved: stock received then reserve succeeds
  Reserved --> Issued: dispatcher confirms pickup
  Reserved --> Cancelled: customer rejects or work order cancelled
  Issued --> InUse: technician collects
  InUse --> Reconciled: consume plus return equals issued
  Reconciled --> [*]
  Cancelled --> [*]
```

| Step | Who | Inventory Service effect | WFM effect |
|---|---|---|---|
| 1. Create requirement | Technician at inspection | None | Row `material_requirements`, status `DRAFT` |
| 2. Availability check | System after customer approval | Read balances | No stock change. Response lists candidate locations. |
| 3. Reserve | System | Increase `reserved` at chosen location | Status `RESERVED`, store `reservationId` |
| 4. Purchase stub | System, only if short | None until “receive” adds `onHand` | Status `SHORT`, repair scheduling blocked |
| 5. Issue / pickup | Dispatcher | Decrease source `onHand` and `reserved`. Increase vehicle `onHand`. | Status `ISSUED` |
| 6. Collect | Technician | No quantity change (already on the vehicle after issue). Optional confirm flag. | Status `COLLECTED` |
| 7. Usage confirmation | Technician during repair | Record consumption. Decrease vehicle `onHand` by used qty. | Store consumed qty |
| 8. Return | Technician or closure | Increase destination `onHand` by unused qty | Store returned qty |
| 9. Reconcile | System at closure | Read-only check: issued = consumed + returned | Closure allowed only when balanced |

**Assumption:** issue happens before the repair visit, from warehouse or store onto the van. If the reserved stock is already on that van, issue does not move stock between locations. It only flips the reservation to issued-to-job so the quantity cannot be used on another order.

---

## 5. Workflow Integration

Inventory gates sit on the existing roof-leak stages. WFM remains the only component that advances the work order.

```mermaid
sequenceDiagram
  actor Tech as Technician
  participant WFM as WFMBackend
  participant Inv as Inventory Service
  actor Disp as Dispatcher

  Tech->>WFM: Submit inspection + material requirement
  WFM->>WFM: Estimate parts plus labour
  Note over WFM: Customer approves estimate
  WFM->>Inv: Check availability
  alt short
    WFM->>WFM: Purchase-request stub, block repair schedule
    Inv-->>WFM: Receive stock demo action
  end
  WFM->>Inv: Reserve
  Inv-->>WFM: reservationId
  Disp->>WFM: Confirm material issue
  WFM->>Inv: Issue to vehicle
  WFM->>WFM: Repair appointment allowed
  Tech->>WFM: Confirm quantities used
  WFM->>Inv: Consume
  WFM->>Inv: Return unused
  WFM->>WFM: QA then customer sign-off
  WFM->>Inv: Reconcile
  WFM->>WFM: Complete work order
```

| Workflow stage | Inventory behaviour | Gate |
|---|---|---|
| Inspection | Requirement is created with the inspection report. No stock movement. | Inspection can be submitted with a requirement. An empty requirement is allowed only if the technician marks “no materials”. |
| Estimation | Parts cost uses the seeded unit cost on each requirement line. | Estimate can be sent before availability is checked. |
| Customer approval | No stock call on reject-and-revise. | Reserve runs only after approval = yes and the repair work order exists. |
| Approval = no | Open reservations must not exist yet. If a previous approval was reversed, cancel reservations. | — |
| Availability / reserve | Called by WFM when the repair work order is created. | — |
| Repair scheduling | Dispatcher confirms issue/pickup, then assigns the repair visit. | Appointment save is rejected unless every line is `RESERVED` and then `ISSUED`, or the job is “no materials”. |
| Repair execution | Technician records used quantity per line. | Task can be marked ready-for-QA with unreconciled lines. Closure cannot. |
| QA fail / rework | Consumption already posted stays posted. Rework adds a new requirement if more material is needed. | Do not auto-return stock because QA failed. |
| Customer sign-off | No stock call. | — |
| Closure | Reconciliation, then complete. | `POST` complete returns 409 `MATERIALS_NOT_RECONCILED` when issued ≠ consumed + returned. |
| Work-order cancel | If status is `RESERVED`, cancel the reservation. If already `ISSUED`, require a return of the full issued quantity before cancel completes. | Cancel is rejected with `MATERIALS_ISSUED` until the return succeeds. |

**Assumption:** inspection and repair are two tasks (or two work orders) linked by the parent order, matching the diagram (“Create Repair Work Order” after approval). Requirements live on the parent order so both tasks see the same lines.

---

## 6. API Design

Two surfaces:

1. **WFM API** — what WFMApp and WFMMobile call.
2. **Inventory Service API** — what WFM calls. The service is the stock authority.

All write requests accept header `Idempotency-Key`. Replaying the same key returns the original success body and does not move stock twice.

### 6.1 WFM API (orchestration)

| Method | Path | When |
|---|---|---|
| `POST` | `/work-orders/{orderId}/material-requirements` | Inspection |
| `GET` | `/work-orders/{orderId}/material-requirements` | Any stage |
| `POST` | `/work-orders/{orderId}/materials/availability` | After approval |
| `POST` | `/work-orders/{orderId}/materials/reserve` | After approval |
| `POST` | `/work-orders/{orderId}/materials/reservations/{reservationId}/cancel` | Reject or cancel |
| `POST` | `/work-orders/{orderId}/materials/issue` | Dispatcher pickup |
| `POST` | `/work-orders/{orderId}/materials/consume` | Technician usage |
| `POST` | `/work-orders/{orderId}/materials/return` | Leftover stock |
| `POST` | `/work-orders/{orderId}/materials/reconcile` | Closure |

WFM fills `workOrderId`, `taskId`, and `technicianId` from the authenticated call. Clients send part and quantity only.

### 6.2 Inventory Service API

| Method | Path | Purpose |
|---|---|---|
| `GET` | `/locations` | List warehouse, store, vehicle |
| `GET` | `/materials` | Catalog |
| `POST` | `/availability` | Available qty by location |
| `POST` | `/reservations` | Hold quantity |
| `POST` | `/reservations/{reservationId}/cancel` | Release hold |
| `POST` | `/material-issues` | Issue / pickup |
| `POST` | `/consumptions` | Technician usage |
| `POST` | `/returns` | Unused material |
| `GET` | `/balances?locationId=&materialId=` | On-hand, reserved, available |

### 6.3 Availability

`POST /availability`

```json
{
  "workOrderId": "WO-10421",
  "preferLocationId": "VAN-TECH-01",
  "lines": [
    { "materialId": "SHINGLE-ARCH-30", "quantity": 8, "uom": "BUNDLE" },
    { "materialId": "SEALANT-ROOF", "quantity": 4, "uom": "TUBE" },
    { "materialId": "FLASH-STEP", "quantity": 10, "uom": "EA" }
  ]
}
```

```json
{
  "allAvailable": true,
  "lines": [
    {
      "materialId": "SHINGLE-ARCH-30",
      "requested": 8,
      "available": 8,
      "sourceLocationId": "WH-CENTRAL",
      "shortfall": 0
    },
    {
      "materialId": "SEALANT-ROOF",
      "requested": 4,
      "available": 4,
      "sourceLocationId": "VAN-TECH-01",
      "shortfall": 0
    },
    {
      "materialId": "FLASH-STEP",
      "requested": 10,
      "available": 10,
      "sourceLocationId": "ST-NORTH",
      "shortfall": 0
    }
  ]
}
```

Shortage example for one line: `available: 2`, `shortfall: 6`, `sourceLocationId: null`. HTTP 200 either way. `allAvailable: false` is not a transport error. WFM then sets the requirement to `SHORT` and does not call reserve for that line.

### 6.4 Reservation

`POST /reservations`

```json
{
  "workOrderId": "WO-10421",
  "materialId": "SHINGLE-ARCH-30",
  "locationId": "WH-CENTRAL",
  "quantity": 8,
  "uom": "BUNDLE"
}
```

```json
{
  "reservationId": "RSV-9001",
  "workOrderId": "WO-10421",
  "materialId": "SHINGLE-ARCH-30",
  "locationId": "WH-CENTRAL",
  "quantity": 8,
  "uom": "BUNDLE",
  "status": "RESERVED"
}
```

Cancel: `POST /reservations/RSV-9001/cancel`

```json
{ "reason": "CUSTOMER_REJECTED" }
```

```json
{ "reservationId": "RSV-9001", "status": "CANCELLED" }
```

Insufficient stock is HTTP 409:

```json
{
  "code": "INSUFFICIENT_STOCK",
  "materialId": "SHINGLE-ARCH-30",
  "locationId": "WH-CENTRAL",
  "requested": 8,
  "available": 3
}
```

### 6.5 Material issue

`POST /material-issues`

```json
{
  "workOrderId": "WO-10421",
  "reservationId": "RSV-9001",
  "toLocationId": "VAN-TECH-01",
  "quantity": 8,
  "issuedBy": "dispatcher.ana"
}
```

```json
{
  "issueId": "ISS-7001",
  "reservationId": "RSV-9001",
  "fromLocationId": "WH-CENTRAL",
  "toLocationId": "VAN-TECH-01",
  "quantity": 8,
  "status": "ISSUED"
}
```

If `toLocationId` equals the reservation location (stock already on the van), `fromLocationId` and `toLocationId` are the same and on-hand does not move. Status still becomes `ISSUED`.

### 6.6 Consumption

`POST /consumptions`

```json
{
  "workOrderId": "WO-10421",
  "issueId": "ISS-7001",
  "materialId": "SHINGLE-ARCH-30",
  "locationId": "VAN-TECH-01",
  "quantity": 6,
  "uom": "BUNDLE",
  "confirmedBy": "tech.jorge",
  "entryMethod": "MANUAL"
}
```

```json
{
  "consumptionId": "CON-3001",
  "issueId": "ISS-7001",
  "quantity": 6,
  "remainingIssued": 2,
  "status": "POSTED"
}
```

`entryMethod` is `MANUAL` in the POC. `SCAN` is accepted later with the same body.

### 6.7 Return

`POST /returns`

```json
{
  "workOrderId": "WO-10421",
  "issueId": "ISS-7001",
  "materialId": "SHINGLE-ARCH-30",
  "fromLocationId": "VAN-TECH-01",
  "toLocationId": "VAN-TECH-01",
  "quantity": 2,
  "uom": "BUNDLE",
  "reason": "UNUSED"
}
```

```json
{
  "returnId": "RET-4001",
  "issueId": "ISS-7001",
  "quantity": 2,
  "status": "POSTED"
}
```

Returning onto the same van means the two bundles stay in vehicle stock and are no longer tied to the job. Returning to `ST-NORTH` moves them to the regional store.

### 6.8 Error body

All business failures use HTTP 409 and this shape:

```json
{
  "code": "INSUFFICIENT_STOCK",
  "message": "WH-CENTRAL has 3 BUNDLE available for SHINGLE-ARCH-30.",
  "retryable": false
}
```

Transport failures and HTTP 503 use `retryable: true`. WFM stores `sync_status = FAILED` and retries. See §8.

---

## 7. Data Model

### 7.1 Where each entity lives

| Entity | Owner | POC storage |
|---|---|---|
| Material | Inventory Service | Seed table `inv_material` |
| Inventory Location | Inventory Service | `inv_location` |
| Inventory (balance) | Inventory Service | `inv_balance` per material + location |
| Material Requirement | WFM | `material_requirements` |
| Reservation | Inventory Service | `inv_reservation` |
| Material Issue | Inventory Service | `inv_material_issue` |
| Consumption | Inventory Service | `inv_consumption` |
| Return | Inventory Service | `inv_return` |

WFM stores the Inventory Service ids (`reservation_id`, `issue_id`) on the requirement so the UI can show status without joining the stock database.

### 7.2 Inventory Service

**Material**

| Column | Example |
|---|---|
| `material_id` | `SHINGLE-ARCH-30` |
| `name` | Architectural shingles |
| `uom` | `BUNDLE`, `TUBE`, `EA`, `ROLL` |
| `unit_cost` | `32.00` (seeded, for the estimate) |

**Inventory Location**

| Column | Example |
|---|---|
| `location_id` | `VAN-TECH-01` |
| `type` | `WAREHOUSE` \| `STORE` \| `VEHICLE` |
| `name` | Jorge’s van |
| `technician_id` | set only when `type = VEHICLE` |

**Inventory (balance)**

| Column | Meaning |
|---|---|
| `material_id`, `location_id` | Unique pair |
| `on_hand` | Physical quantity |
| `reserved` | Sum of active reservations at this location |

`available` is computed: `on_hand - reserved`. It is not stored.

**Reservation, Material Issue, Consumption, Return**

| Entity | Key fields |
|---|---|
| Reservation | `reservation_id`, `work_order_id`, `material_id`, `location_id`, `quantity`, `status` (`RESERVED`, `CANCELLED`, `ISSUED`) |
| Material Issue | `issue_id`, `reservation_id`, `from_location_id`, `to_location_id`, `quantity`, `status` (`ISSUED`) |
| Consumption | `consumption_id`, `issue_id`, `quantity`, `entry_method`, `confirmed_by` |
| Return | `return_id`, `issue_id`, `from_location_id`, `to_location_id`, `quantity`, `reason` (`UNUSED`) |

Each write table has `idempotency_key` unique.

### 7.3 WFM — `material_requirements`

| Column | Meaning |
|---|---|
| `id` | WFM id |
| `work_order_id` | Parent roof-leak order |
| `task_id` | Inspection task that created it |
| `material_id`, `quantity`, `uom` | Demand |
| `status` | `DRAFT`, `SHORT`, `RESERVED`, `ISSUED`, `COLLECTED`, `RECONCILED`, `CANCELLED` |
| `reservation_id`, `issue_id` | Inventory Service ids |
| `source_location_id` | Where it was reserved |
| `qty_issued`, `qty_consumed`, `qty_returned` | Cached totals for the UI and the closure gate |
| `sync_status` | `SYNCED` or `FAILED` |
| `sync_error` | Last Inventory Service error code |
| `idempotency_key` | Copied from the client or generated by WFM per operation |

**Assumption:** one requirement line per material per work order. A second inspection edit updates quantity while status is `DRAFT`. After `RESERVED`, quantity changes cancel and re-reserve.

### 7.4 Demo seed

| Location | Type | Starting stock (illustrative) |
|---|---|---|
| `WH-CENTRAL` | Warehouse | Shingles 40, sealant 10, flashing 20, underlayment 15 |
| `ST-NORTH` | Store | Shingles 6, sealant 8, flashing 24, underlayment 4 |
| `VAN-TECH-01` | Vehicle | Shingles 0, sealant 6, flashing 4, underlayment 1 |

| Material id | Name | UOM |
|---|---|---|
| `SHINGLE-ARCH-30` | Architectural shingles | BUNDLE |
| `SEALANT-ROOF` | Roofing sealant | TUBE |
| `FLASH-STEP` | Step flashing | EA |
| `UNDERLAY-SYN` | Synthetic underlayment | ROLL |

---

## 8. Business Rules and Error Handling

| Rule | Behaviour | HTTP |
|---|---|---|
| Insufficient stock | Do not create a partial reservation. WFM marks the line `SHORT` and opens the purchase-request stub. | 409 `INSUFFICIENT_STOCK` |
| Reservation cancel | Allowed only while status is `RESERVED`. Decreases `reserved`. No on-hand change. | 200, or 409 `RESERVATION_NOT_CANCELLABLE` if already issued |
| Cancel after issue | WFM must return the full issued quantity first, then the work order may cancel. | 409 `MATERIALS_ISSUED` from WFM |
| Unused materials | Closure calls reconcile. If `qty_issued > qty_consumed + qty_returned`, WFM does not complete the order. The return API is the way to clear the gap. | 409 `MATERIALS_NOT_RECONCILED` |
| Over-consume | Consumed quantity cannot exceed issued minus already consumed minus already returned. | 409 `QUANTITY_EXCEEDS_ISSUED` |
| Over-return | Same ceiling. | 409 `QUANTITY_EXCEEDS_ISSUED` |
| Duplicate request | Same `Idempotency-Key` and same body returns the first response. Same key and a different body is rejected. | 200 replay, or 409 `IDEMPOTENCY_CONFLICT` |
| Duplicate requirement | Second `POST` for the same work order + `material_id` while a non-cancelled line exists. | 409 `DUPLICATE_REQUIREMENT` |
| Failed inventory update | WFM has committed the intent (for example “issue requested”) but the Inventory Service timed out. `sync_status = FAILED`. A retry job resubmits the same idempotency key. The work order does not advance to the next gate. | 503, `retryable: true` |
| Stale reservation | Not in the POC. Holds do not expire. | — |
| Concurrent reserve | Inventory Service updates the balance row in one transaction. The loser gets `INSUFFICIENT_STOCK`. | 409 |

Retry policy (WFM): 3 attempts, backoff 1s / 5s / 30s, same `Idempotency-Key`. After that, the line stays `FAILED` and the dispatcher sees “inventory update failed — retry”. No compensating stock edit in WFM, because WFM does not hold balances.

Customer rejection before issue cancels every `RESERVED` line. Rejection after issue follows the cancel-after-issue rule.

QA failure does not reverse consumption. Materials already used on a roof that must be reworked stay consumed.

---

## 9. POC Demo Scenario

**Job:** Roof leak at 18 Cedar Lane. Technician Jorge (`VAN-TECH-01`). Inspection finds damaged shingles, open flashing, and a seam that needs sealant.

**Requirement**

| Material | Qty | Seeded availability used by the demo |
|---|---|---|
| `SHINGLE-ARCH-30` | 8 BUNDLE | Van 0, store 6, warehouse 40 → reserve warehouse |
| `SEALANT-ROOF` | 4 TUBE | Van 6 → reserve van |
| `FLASH-STEP` | 10 EA | Van 4, store 24 → reserve store |

### Steps

1. Customer submits a roof-leak request. WFM creates the inspection work order. No inventory call.
2. Dispatcher schedules the inspection and assigns Jorge.
3. Jorge checks in, completes the safety check, and submits the inspection with the three lines above. WFM writes three `DRAFT` requirements.
4. WFM builds the estimate (seeded unit cost × quantity, plus labour). The customer approves.
5. WFM creates the repair work order and calls `POST /availability`. All three lines are available at the locations in the table.
6. WFM calls `POST /reservations` three times. Warehouse reserved +8 shingles. Van reserved +4 sealant (on-hand unchanged). Store reserved +10 flashing.
7. Dispatcher confirms issue/pickup.
   - Shingles: issue `WH-CENTRAL` → `VAN-TECH-01` (on-hand 40 → 32 at warehouse, van shingles 0 → 8).
   - Sealant: issue on the van (no movement, status `ISSUED`).
   - Flashing: issue `ST-NORTH` → `VAN-TECH-01`.
8. Repair scheduling is now allowed. Dispatcher books the repair visit.
9. Jorge collects from the van (confirm only). At the roof he uses 6 bundles, 3 tubes, and 10 flashing pieces (`entryMethod: MANUAL`).
10. WFM posts three consumptions. Van on-hand drops by those amounts. Remaining issued: 2 bundles and 1 tube.
11. Jorge returns 2 bundles and 1 tube onto `VAN-TECH-01` with reason `UNUSED`. They stay on the van, no longer reserved.
12. QA passes. Customer signs. WFM reconcile sees issued = consumed + returned on every line.
13. WFM completes the work order, notifies the customer, and writes the service report. Stock system of record (the Inventory Service in this POC) already shows the new balances. No UIM update.

**Shortage variant (optional beat in the same demo):** ask for 50 bundles. Availability returns `shortfall: 10` if warehouse + store + van cannot cover it. Repair scheduling stays blocked. Presenter uses “receive stock” for 10 bundles at `WH-CENTRAL`, then reserve succeeds.

**Failure beat:** kill the Inventory Service during consumption. WFM shows sync failed. Restart the service and retry. The same idempotency key posts once. Closure stays blocked until reconcile is balanced.

---

## 10. Implementation Plan

### 10.1 Development tasks

| # | Task | Owner | Done when |
|---|---|---|---|
| 1 | Seed materials, three locations, and balances in the Inventory Service | Inventory Service | `GET /balances` matches §7.4 |
| 2 | Implement availability, reserve, cancel, issue, consume, return with idempotency and the error codes in §8 | Inventory Service | Service tests cover short stock, replay, and over-consume |
| 3 | Add `material_requirements` in WFM (Flyway migration) | WFM | Requirement can be created and listed on an order |
| 4 | `MaterialInventoryClient` + no-op implementation and config property | WFM | App starts with the client pointed at the stub or turned off |
| 5 | Orchestration: availability and reserve after repair-order creation; cancel on customer reject | WFM | Approval path reserves; reject path releases |
| 6 | Issue endpoint for the dispatcher; block repair scheduling until issued | WFM | Appointment API returns 409 while any line is not `ISSUED` |
| 7 | Mobile usage and return calls; cache qty on the requirement | WFMMobile + WFM | Technician can post 6 of 8 and return 2 |
| 8 | Closure reconcile gate | WFM | Complete returns 409 until balanced, then 200 |
| 9 | Retry job for `sync_status = FAILED` | WFM | Timeout then retry does not double-post |
| 10 | Dispatcher panel: lines, location, status, shortage, retry | WFMApp | Demo can be driven from the admin UI |

Device inventory (`/api/v1/inventory/devices`, `asset_reservations`) is not modified.

### 10.2 Integration points

| Point | Integration |
|---|---|
| Estimate | Read requirement lines and seeded `unit_cost`. No price API. |
| Customer approval transition | Trigger reserve. Trigger cancel if approval is reversed. |
| Repair scheduling | Read requirement status before saving the appointment. |
| Material issue action | Dispatcher action on the repair task. |
| Repair task completion | Allow ready-for-QA. Do not treat it as stock reconciliation. |
| Work-order complete | Call reconcile first. |
| Work-order cancel | Cancel reservation or require full return. |
| Inventory Service base URL | `wfm.integration.material-inventory.base-url`, same operational pattern as the current inventory stub URL. |

### 10.3 Testing

| Layer | Cases |
|---|---|
| Inventory Service | Reserve reduces available and not on-hand. Issue moves on-hand. Second reserve of the last units returns `INSUFFICIENT_STOCK`. Idempotent replay. Cancel after issue rejected. |
| WFM orchestration | Approval reserves. Reject cancels. Scheduling blocked while `DRAFT` or `SHORT`. Closure blocked while unused qty remains. |
| Failure | Inventory Service 503 → `sync_status = FAILED` → retry with the same key → one consumption row. |
| Demo script | §9 happy path plus the shortage variant, executed through WFMApp and one mobile usage call. |

### 10.4 Expected outcomes

- A roof-leak repair cannot be scheduled until each material line is reserved and issued.
- Warehouse, regional store, and van balances change only inside the Inventory Service, and they match issued, consumed, and returned quantities.
- Closure is impossible while unused issued material is still open.
- A failed stock call is visible and retryable, and it does not move quantity twice.
- Serialized device assignment continues to use the existing UIM/stub path, unchanged.

### 10.5 POC versus later

| Now | Later |
|---|---|
| Inventory Service is the stock system of record | Inventory Service syncs to ERP, or to UIM if §3.4 is answered |
| Manual quantity entry | Scan calls the same consume API with `entryMethod: SCAN` |
| One van, one store, one warehouse | Replenishment rules and more locations |
| Purchase request is a status | Purchase order and receipt |
| Seeded unit cost | Price from the estimate’s parts catalog |
| Holds never expire | Reservation TTL and release job |

---

## Assumptions (summary)

1. FSM/WFM is the workflow owner. The Inventory Service is the stock owner.
2. For the POC the Inventory Service is the system of record. It is implemented beside the current UIM stub, with different resources.
3. Materials are quantity-tracked consumables. They are not UIM physical devices.
4. Oracle UIM remains on the serialized-device path only, until the questions in §3.4 are confirmed.
5. One line per material per work order. Prefer van, then regional store, then central warehouse.
6. Issue moves stock onto the assigned technician’s vehicle before the repair visit.
7. QA failure does not reverse consumption.
8. Mobile and the admin UI call WFM only.
