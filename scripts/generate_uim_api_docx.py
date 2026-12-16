#!/usr/bin/env python3
"""Generate the UIM Device Search & Assign API reference as a native .docx.

Usage:
    pip install python-docx
    python scripts/generate_uim_api_docx.py

Output:
    docs/design/UIM-Device-Search-Assign-API.docx
"""
from pathlib import Path

from docx import Document
from docx.shared import Pt, RGBColor
from docx.enum.text import WD_ALIGN_PARAGRAPH

OUT = Path(__file__).resolve().parents[1] / "docs" / "design" / "UIM-Device-Search-Assign-API.docx"

NAVY = RGBColor(0x00, 0x33, 0x66)
GREY = RGBColor(0x5A, 0x5A, 0x5A)


def mono(cell_or_para, text):
    run = cell_or_para.add_run(text)
    run.font.name = "Consolas"
    run.font.size = Pt(9)
    return run


def code_block(doc, lines):
    for ln in lines:
        p = doc.add_paragraph()
        p.paragraph_format.space_after = Pt(0)
        mono(p, ln)


def kv_table(doc, headers, rows):
    table = doc.add_table(rows=1, cols=len(headers))
    table.style = "Light Grid Accent 1"
    hdr = table.rows[0].cells
    for i, h in enumerate(headers):
        hdr[i].text = ""
        r = hdr[i].paragraphs[0].add_run(h)
        r.bold = True
    for row in rows:
        cells = table.add_row().cells
        for i, val in enumerate(row):
            cells[i].text = ""
            mono(cells[i].paragraphs[0], val)
    doc.add_paragraph()


def h(doc, text, size, color=NAVY):
    p = doc.add_paragraph()
    r = p.add_run(text)
    r.bold = True
    r.font.size = Pt(size)
    r.font.color.rgb = color
    return p


def main():
    doc = Document()

    title = doc.add_paragraph()
    tr = title.add_run("WFM \u2192 Oracle UIM")
    tr.bold = True
    tr.font.size = Pt(24)
    tr.font.color.rgb = NAVY

    sub = doc.add_paragraph()
    sr = sub.add_run(
        "Device Search, Assign, Confirmation & Asset Tracking \u2013 UIM API Call Reference"
    )
    sr.bold = True
    sr.font.size = Pt(16)
    sr.font.color.rgb = NAVY

    meta = doc.add_paragraph()
    mr = meta.add_run(
        "Version 2.1  \u2022  2026-06-15  \u2022  Oracle UIM 8.0 REST API (v4)  "
        "\u2022  Scope: WFM Mobile, WFM App (UI), WFM Backend"
    )
    mr.font.size = Pt(9)
    mr.font.color.rgb = GREY
    note = doc.add_paragraph()
    nr = note.add_run(
        "v2.1 adds: real-time live tracking of devices, technicians, and inventory movement "
        "during field operations (\u00a716)."
    )
    nr.font.size = Pt(9)
    nr.italic = True
    nr.font.color.rgb = RGBColor(0x80, 0x00, 0x00)

    # 1. Purpose & Scope
    h(doc, "1. Purpose & Scope", 16)
    doc.add_paragraph(
        "This document lists the exact Oracle UIM REST APIs invoked to search for devices, "
        "assign (reserve) devices to a work order/task, confirm actual usage, drive inventory "
        "consumption, and perform asset lifecycle tracking, as initiated from WFM Mobile and "
        "WFM App (UI). For each user action it shows the WFM Backend endpoint the client calls "
        "and the UIM API(s) the backend calls in turn."
    )
    p = doc.add_paragraph()
    p.add_run("Scope enhancement (POC): ").bold = True
    p.add_run(
        "full inventory lifecycle from reservation through consumption/installation, plus asset "
        "tracking in UIM, across multiple stock locations."
    )
    h(doc, "1.1 Inventory Sources & Stock Visibility", 13)
    for n in [
        "Central Warehouse \u2013 bulk stock holding.",
        "Regional Stores \u2013 distributed depots near service areas.",
        "Technician Van Stock \u2013 mobile stock carried by the field technician.",
    ]:
        doc.add_paragraph(n, style="List Bullet")
    doc.add_paragraph(
        "The system must provide stock visibility across all locations; each UIM resource is "
        "tagged with its stock location (Equipment.networkLocation, a geographic place, or a "
        "resourceCharacteristic such as stockLocation) for location-aware search and reservation."
    )

    # 2. Architecture
    h(doc, "2. Important Architecture Rule", 16)
    doc.add_paragraph(
        "WFM Mobile and WFM App never call Oracle UIM directly. All UIM access is brokered by "
        "WFM Backend, which holds the UIM Basic-Auth credentials, enforces business rules, and "
        "records assignment linkage. The flow is always two hops:"
    )
    code_block(doc, ["WFM Mobile / WFM App  ->  WFM Backend (/api/v1/inventory)  ->  Oracle UIM REST (v4)"])
    doc.add_paragraph(
        "WFM Mobile calls WFM Backend over JWT REST. WFM App (UI) calls WFM Backend through its "
        "Next.js BFF proxy (/api/backend/intservices/...). The 'UIM APIs called from Mobile/App' "
        "are precisely the UIM APIs WFM Backend invokes on their behalf."
    )

    # 3. Base URL & conventions
    h(doc, "3. UIM Base URL & Conventions", 16)
    code_block(doc, ["http://<host>:<port>/Inventory/RSOpenAPI/resourceInventoryManagement/v4"])
    kv_table(
        doc,
        ["Aspect", "Value"],
        [
            ["Authentication", "HTTP Basic (set by WFM Backend only)"],
            ["Search media type", "application/json"],
            ["PATCH media type", "application/merge-patch+json | application/json-patch+json"],
            ["Pagination", "limit (default 200, max 10000), offset; X-TOTAL-COUNT header"],
            ["Filter operators", ".eq (==), .gte (>=), .lte (<=), .regex"],
            ["@type", "required for optimal search results"],
            ["Device @type values", "PhysicalDevice, Equipment, LogicalDevice, EquipmentHolder, ..."],
        ],
    )

    # 4. Search
    h(doc, "4. OPERATION 1 \u2013 Search for a Device", 16)
    doc.add_paragraph(
        "Client action \u2013 WFM Mobile: Task Detail > Add Device > Device Search (part number, "
        "scan serial, or enter UIM resource/part id). WFM App (UI): device picker on order/task."
    )
    p = doc.add_paragraph(); p.add_run("WFM Backend endpoint both clients call:").bold = True
    code_block(doc, [
        "GET /api/v1/inventory/devices/search",
        "    ?q=&partNumber=&serialNumber=&resourceId=&type=&availableOnly=true&limit=&offset=",
    ])
    p = doc.add_paragraph(); p.add_run("UIM APIs invoked by WFM Backend for search:").bold = True
    kv_table(
        doc,
        ["#", "Purpose", "Method", "UIM Path"],
        [
            ["S1", "Physical devices by part number/serial (primary)", "GET",
             "/physicalDevice?partNumber=<pn>&resourceStatus=Available&lifecycleSubState=UNASSIGNED"],
            ["S2", "Equipment by part number/serial", "GET",
             "/equipment?partNumber=<pn>&serialNumber=<sn>&resourceStatus=Available"],
            ["S3", "Logical devices by part number", "GET",
             "/logicalDevice?partNumber=<pn>&resourceStatus=Available"],
            ["S4", "Generic search / custom characteristics", "GET",
             "/resource?@type=PhysicalDevice&resourceCharacteristic.partNumber=<pn>"],
            ["S5", "Lookup by Part ID (resource id)", "GET", "/resource/<id>  |  /physicalDevice/<id>"],
            ["S6", "Location-scoped (multi-location stock)", "GET",
             "/equipment?...&networkLocation=<placeId>  |  ?resourceCharacteristic.stockLocation=VAN-123"],
            ["S7", "Optional detail expansion", "GET",
             "/resource/<id>?expand=resourceRelationship.PARENT&depth=1"],
        ],
    )
    doc.add_paragraph(
        "Backend fans out S1\u2013S6 across configured types/locations in parallel, drops non-Available "
        "results, excludes already-reserved devices, and ranks by nearest stock (Van \u2192 Regional "
        "\u2192 Central)."
    )
    p = doc.add_paragraph(); p.add_run("Sample UIM search response (fields):").bold = True
    code_block(doc, [
        "id = 4-1650004        @type = PhysicalDevice    name = ONT-GPON",
        "partNumber = ONT-3200 serialNumber = SN123456   vendorName = Nokia",
        "resourceStatus = Available   lifecycleState = UNAVAILABLE   lifecycleSubState = UNASSIGNED",
    ])

    # 5. Assign
    h(doc, "5. OPERATION 2 \u2013 Assign (Reserve) a Device", 16)
    doc.add_paragraph(
        "Client action \u2013 WFM Mobile: search result > Assign/Reserve on the open task. "
        "WFM App (UI): assign device to order/task."
    )
    p = doc.add_paragraph(); p.add_run("WFM Backend endpoint both clients call:").bold = True
    code_block(doc, [
        "POST /api/v1/inventory/tasks/<taskId>/devices",
        "    body: resourceId, resourceType, partNumber, serialNumber, stockLocation",
    ])
    h(doc, "5.2 Stock Reservation Scope (Multi-location)", 13)
    for n in [
        "Warehouse stock reservation (Central / Regional).",
        "Technician Van stock reservation.",
        "Location-based inventory selection (client passes or backend infers location).",
        "Nearest-stock priority: Van \u2192 Regional \u2192 Central unless overridden.",
    ]:
        doc.add_paragraph(n, style="List Bullet")
    p = doc.add_paragraph(); p.add_run("UIM APIs invoked by WFM Backend for assign:").bold = True
    kv_table(
        doc,
        ["#", "Purpose", "Method", "UIM Path"],
        [
            ["A1", "Availability pre-check", "GET", "/resource/<resourceId>"],
            ["A2", "Reserve resource (status -> Reserved)", "POST",
             "/resourceReservation/<reservationNumber>/reserveResource"],
            ["A2-alt", "BULK reserve multiple parts under one reservation", "POST", "/resourceReservation"],
            ["A3", "Confirm reservation (read-back)", "GET",
             "/resourceReservation/<reservationNumber>  |  /resourceReservation/resource/id/<id>"],
        ],
    )
    doc.add_paragraph(
        "A2-alt (BULK): one task often needs Fiber cable + ONT + Connectors. The bulk reservation "
        "API reserves all devices under a single reservation number for efficiency."
    )
    p = doc.add_paragraph(); p.add_run("Sample BULK reserve request (fields):").bold = True
    code_block(doc, [
        "POST /resourceReservation",
        "reservationNumber = WFM-default-ORD-001-TASK-42  reservationType = Shortterm",
        "reservedForType = Order  reservedFor = ORD-001  reason = van stock VAN-123",
        "resources:",
        "  - resourceId = 4-1650004  @type = PhysicalDevice    (ONT)",
        "  - resourceId = 4-1650220  @type = Equipment         (Fiber cable)",
        "  - resourceId = 4-1650333  @type = PhysicalConnector (connectors)",
    ])
    h(doc, "5.5 Result in UIM (reserve + post-completion consumption)", 13)
    doc.add_paragraph(
        "On reserve: resourceStatus Available -> Reserved. On task completion (inventory update "
        "flow): reserved device -> Installed/Consumed, stock reduced permanently, ownership "
        "updated to Customer/Network."
    )
    code_block(doc, [
        "PATCH /resource/<id>   (application/merge-patch+json)",
        "  lifecycleState = INSTALLED   lifecycleSubState = ASSIGNED",
    ])
    doc.add_paragraph(
        "Note: 'Assigned/Consumed' maps to lifecycleSubState=ASSIGNED with lifecycleState=INSTALLED; "
        "resourceStatus has no 'Assigned' value. The reservation is then cleared so the device is "
        "truly consumed, not merely held."
    )

    # 6. Operation 3 - Technician Confirmation
    h(doc, "6. OPERATION 3 \u2013 Technician Confirmation (Usage)", 16)
    doc.add_paragraph(
        "During task execution the technician confirms the actual parts used (which reserved "
        "devices were installed, used quantity for consumables, final serials). This converts a "
        "reservation into permanent consumption."
    )
    p = doc.add_paragraph(); p.add_run("WFM Backend endpoint:").bold = True
    code_block(doc, [
        "POST /api/v1/inventory/tasks/<taskId>/devices/<assignmentId>/confirm",
        "    body: status=installed|consumed, usedQuantity, serialNumber, customerId, serviceId, location",
    ])
    p = doc.add_paragraph(); p.add_run("Outcome:").bold = True
    for n in [
        "Device status updated to Consumed / Installed.",
        "Inventory reduced permanently from source stock.",
        "Asset lifecycle updated in UIM (see Operation 4).",
    ]:
        doc.add_paragraph(n, style="List Bullet")
    p = doc.add_paragraph(); p.add_run("UIM APIs invoked for confirmation/consumption:").bold = True
    kv_table(
        doc,
        ["#", "Purpose", "Method", "UIM Path"],
        [
            ["C1", "Mark device installed/consumed", "PATCH",
             "/physicalDevice/<id>  lifecycleState=INSTALLED, lifecycleSubState=ASSIGNED"],
            ["C2", "Clear reservation (consume)", "POST", "/resourceReservation/unreserveResources"],
            ["C3", "Reduce consumable stock quantity", "PATCH",
             "/resource/<id>  resourceCharacteristic.availableQuantity=<remaining>"],
            ["C4", "Record customer/service/location", "PATCH",
             "/resource/<id>  customerId, serviceId, place"],
        ],
    )

    # 7. Operation 4 - Asset Tracking
    h(doc, "7. OPERATION 4 \u2013 Asset Tracking", 16)
    doc.add_paragraph(
        "Track device lifecycle end-to-end (critical for ONT, Router, Fiber) and maintain asset "
        "ownership in UIM."
    )
    code_block(doc, ["Available  ->  Reserved  ->  Installed  ->  Active"])
    p = doc.add_paragraph(); p.add_run("Captured: ").bold = True
    p.add_run("Customer ID, Location, Service association. UIM linkage required for ownership.")
    code_block(doc, [
        "Available  : resourceStatus=Available, lifecycleSubState=UNASSIGNED",
        "Reserved   : resourceStatus=Reserved (via resourceReservation)",
        "Installed  : lifecycleState=INSTALLED, lifecycleSubState=ASSIGNED",
        "Active     : lifecycleState=INSTALLED + service association (in-service)",
    ])
    p = doc.add_paragraph(); p.add_run("WFM Backend + UIM APIs:").bold = True
    kv_table(
        doc,
        ["#", "Purpose", "Method", "Path"],
        [
            ["", "Asset + ownership (client)", "GET", "/api/v1/inventory/assets/<resourceId>"],
            ["", "Lifecycle history (client)", "GET", "/api/v1/inventory/assets/<resourceId>/history"],
            ["T1", "Read state + relationships (UIM)", "GET",
             "/resource/<id>?expand=resourceRelationship.PARENT,ASSOCIATES&depth=1"],
            ["T2", "Set ownership/service/location (UIM)", "PATCH",
             "/resource/<id>  customerId, serviceId, place"],
            ["T3", "Move to Active when service activated (UIM)", "PATCH",
             "/resource/<id>  lifecycleState=INSTALLED + service relationship"],
        ],
    )

    # 8. Supporting
    h(doc, "8. Supporting APIs (assign workflow)", 16)
    kv_table(
        doc,
        ["Action", "Client (WFM Backend)", "UIM API"],
        [
            ["View task devices", "GET /api/v1/inventory/tasks/<taskId>/devices",
             "GET /resourceReservation/resource/id/<id>"],
            ["Unassign/release", "DELETE /api/v1/inventory/tasks/<taskId>/devices/<assignmentId>",
             "POST /resourceReservation/unreserveResources"],
            ["Delete reservation", "(admin)", "DELETE /resourceReservation/<reservationNumber>"],
        ],
    )

    # 9. Consolidated list
    h(doc, "9. Consolidated UIM API List", 16)
    code_block(doc, [
        "SEARCH",
        "  1. GET  /physicalDevice?partNumber=..&resourceStatus=Available",
        "  2. GET  /equipment?partNumber=..&serialNumber=..",
        "  3. GET  /logicalDevice?partNumber=..",
        "  4. GET  /resource?@type=..&resourceCharacteristic.partNumber=..",
        "  5. GET  /resource/<id>                          (lookup by part id)",
        "  6. GET  /equipment?...&networkLocation=<placeId>  (location-scoped)",
        "ASSIGN / RESERVE",
        "  7. GET  /resource/<id>                          (availability pre-check)",
        "  8. POST /resourceReservation/<rn>/reserveResource (single)",
        "  9. POST /resourceReservation                     (BULK - multi-device)",
        "  10. GET /resourceReservation/<rn>                (confirm)",
        "CONFIRMATION / CONSUMPTION",
        "  11. PATCH /physicalDevice/<id> INSTALLED/ASSIGNED",
        "  12. POST  /resourceReservation/unreserveResources",
        "  13. PATCH /resource/<id> availableQuantity (stock reduce)",
        "ASSET TRACKING",
        "  14. GET   /resource/<id>?expand=resourceRelationship...",
        "  15. PATCH /resource/<id> customerId/serviceId/place",
        "RELEASE / UNASSIGN",
        "  16. POST   /resourceReservation/unreserveResources",
        "  17. DELETE /resourceReservation/<rn>",
    ])

    # 10. Sequence
    h(doc, "10. End-to-end Sequence (Search -> Reserve -> Confirm -> Asset)", 16)
    code_block(doc, [
        "Mobile/App        WFM Backend                         Oracle UIM",
        "search ------->   GET /inventory/devices/search",
        "                  -------------------------------->   GET /physicalDevice?partNumber=..&location=..",
        "                  <--------------------------------   200 [ Available @ locations ]",
        "<----------       200 merged + nearest-stock ranked",
        "",
        "assign ------->   POST /inventory/tasks/<id>/devices",
        "                  -------------------------------->   GET /resource/<id> (Available?)",
        "                  -------------------------------->   POST /resourceReservation (BULK)",
        "                  <--------------------------------   200 Reserved",
        "                  [ INSERT task_device_assignments = reserved + audit ]",
        "<----------       201 assignment (Reserved)",
        "",
        "confirm ----->    POST /inventory/tasks/<id>/devices/<aid>/confirm",
        "                  -------------------------------->   PATCH /physicalDevice/<id> INSTALLED/ASSIGNED",
        "                  -------------------------------->   POST /resourceReservation/unreserveResources",
        "                  -------------------------------->   PATCH /resource/<id> customerId/serviceId/place",
        "                  [ UPDATE assignment = installed/consumed + audit ]",
        "<----------       200 consumed (asset = Active)",
    ])

    # 11. Error handling
    h(doc, "11. Error Handling & Retry", 16)
    for n in [
        "Reservation failure -> retry with backoff (idempotent on reservation number); persistent "
        "failure returns 502 and no assignment row is created.",
        "Conflict (already reserved) -> re-fetch device, remove from available list, prompt to pick another.",
        "Timeout -> mark pending; scheduled retry job re-attempts reserve/install/unreserve.",
        "Partial bulk failure -> per-device status tracked; failed devices reported for retry.",
    ]:
        doc.add_paragraph(n, style="List Bullet")

    # 12. Mobile offline
    h(doc, "12. Mobile Offline Handling (WFM Mobile)", 16)
    for n in [
        "Offline assignment capture queued locally.",
        "Sync on reconnect: queued assignments/confirmations replayed to backend, which calls UIM.",
        "Duplicate prevention via client idempotency key + deterministic reservation number.",
        "Conflict resolution if device was taken by another technician while offline.",
    ]:
        doc.add_paragraph(n, style="List Bullet")

    # 13. Audit
    h(doc, "13. Audit & Tracking", 16)
    for n in [
        "Who reserved each device (user id, timestamp, stock location).",
        "Usage confirmation (who, quantity, serials, customer/service).",
        "Lifecycle history of every state change (Available -> Reserved -> Installed -> Active/released).",
    ]:
        doc.add_paragraph(n, style="List Bullet")
    doc.add_paragraph(
        "Persisted in WFM (uim_integration_audit + task_device_assignments timestamps) and "
        "correlated with UIM resourceVersion; every UIM request/response logged with a correlation id."
    )

    # 14. SLA
    h(doc, "14. SLA Impact", 16)
    for n in [
        "Stock unavailable -> task SLA reflects stock-wait; scheduled start deferred.",
        "Reservation failure -> escalation/notification to dispatcher/lead.",
        "Inventory availability feeds scheduling/auto-assignment so jobs are not dispatched without reservable stock.",
    ]:
        doc.add_paragraph(n, style="List Bullet")

    # 15. Notes
    h(doc, "15. Notes & Tenant Validation", 16)
    for n in [
        "'Available' filter in your tenant may combine resourceStatus=Available with a specific "
        "lifecycleState/lifecycleSubState (often UNAVAILABLE + UNASSIGNED for warehouse stock).",
        "Stock-location modelling (networkLocation vs geographic place vs stockLocation characteristic) is tenant-specific.",
        "reservationType (Shortterm/Longterm) and expiryDate are tenant policy.",
        "'Consumed/Installed' maps to lifecycleState=INSTALLED + lifecycleSubState=ASSIGNED; resourceStatus has no 'Assigned'.",
        "Consumable quantity reduction needs a quantity-bearing characteristic/stock resource; serialized devices move by state.",
        "@type is required for reliable search on /resource queries.",
        "All UIM calls use Basic Auth injected by WFM Backend; credentials never leave the server.",
        "WFM App (UI) reaches the same backend endpoints via its BFF proxy (/api/backend/intservices/...).",
    ]:
        doc.add_paragraph(n, style="List Bullet")

    # 16. Operation 5 - Live Tracking
    h(doc, "16. OPERATION 5 \u2013 Live Tracking of Assigned Devices", 16)
    p = doc.add_paragraph(); p.add_run("FMS \u2192 Oracle UIM Live Tracking").bold = True
    h(doc, "16.1 Purpose", 13)
    doc.add_paragraph(
        "Extends the WFM-UIM integration with real-time live tracking of devices, technicians, "
        "and inventory movement during field operations, for devices reserved/assigned to order tasks."
    )
    h(doc, "16.2 Live Tracking Capability", 13)
    doc.add_paragraph(
        "Real-time visibility of device movement, technician activity, and inventory status across "
        "warehouse, van stock, and customer locations. Complements the lifecycle states in \u00a77 by "
        "tracking physical position and in-transit movement between lifecycle milestones."
    )
    h(doc, "16.3 What is Tracked", 13)
    for n in [
        "Device movement \u2013 Warehouse \u2192 Van \u2192 Customer.",
        "Technician GPS location \u2013 current position of the field technician.",
        "Device assignment status \u2013 which task/order a device is bound to and its tracking state.",
        "Inventory position across locations \u2013 where each tracked unit physically is right now.",
    ]:
        doc.add_paragraph(n, style="List Bullet")
    h(doc, "16.4 Architecture", 13)
    code_block(doc, ["WFM Mobile  ->  WFM Backend  ->  Tracking Store  ->  Oracle UIM (final updates only)"])
    for n in [
        "WFM Mobile streams location/movement events (GPS, scans, status changes) to WFM Backend.",
        "WFM Backend validates, correlates to task_device_assignments, persists to Tracking Store.",
        "Tracking Store holds live position + event history (time-series/cache); serves live queries.",
        "Oracle UIM updated only on key state transitions (install/ownership), never per GPS ping.",
    ]:
        doc.add_paragraph(n, style="List Bullet")
    doc.add_paragraph(
        "Design rule: high-frequency tracking lives in the Tracking Store; UIM receives only "
        "milestone updates via PATCH /resource (\u00a716.7). Preserves the \u00a72 rule (Mobile/App never call UIM directly)."
    )
    h(doc, "16.5 WFM Backend APIs", 13)
    kv_table(
        doc,
        ["#", "Purpose", "Method", "Endpoint"],
        [
            ["L1", "Report a device location/movement event", "POST", "/api/v1/devices/{id}/location"],
            ["L2", "Get device tracking timeline / current position", "GET", "/api/v1/devices/{id}/tracking"],
            ["L3", "Get current stock carried by a technician (van)", "GET", "/api/v1/technicians/{id}/stock"],
            ["L4", "Live feed of all tracked devices/technicians", "GET", "/api/v1/tracking/live"],
        ],
    )
    p = doc.add_paragraph(); p.add_run("Sample - report a movement event (L1):").bold = True
    code_block(doc, [
        "POST /api/v1/devices/4-1650004/location   Content-Type: application/json",
        "event = DEVICE_IN_TRANSIT",
        "taskId = TASK-42   orderId = ORD-001   technicianId = TECH-7",
        "lat = 12.9716   lng = 77.5946   accuracyM = 8",
        "fromLocation = WAREHOUSE-CENTRAL   toLocation = CUST-SITE-9921",
        "timestamp = 2026-06-15T14:21:05Z",
    ])
    h(doc, "16.6 Event Model", 13)
    kv_table(
        doc,
        ["Event", "Meaning", "Triggers UIM?"],
        [
            ["DEVICE_RESERVED", "Reserved against a task (mirrors \u00a75)", "No"],
            ["DEVICE_LOADED_TO_VAN", "Picked from warehouse/store onto van", "No"],
            ["DEVICE_IN_TRANSIT", "Moving toward the customer site", "No"],
            ["DEVICE_ON_SITE", "Arrived at the customer location", "No"],
            ["DEVICE_INSTALLED", "Installed/consumed at site", "Yes (install + ownership)"],
            ["DEVICE_RELEASED", "Returned/unreserved (not used)", "Yes (unreserve -> Available)"],
        ],
    )
    code_block(doc, [
        "RESERVED -> LOADED_TO_VAN -> IN_TRANSIT -> ON_SITE -> INSTALLED",
        "                                             \\----> RELEASED",
    ])
    h(doc, "16.7 UIM Integration (milestone updates only)", 13)
    kv_table(
        doc,
        ["Tracking event", "UIM call", "Cross-ref"],
        [
            ["DEVICE_INSTALLED", "PATCH /resource/<id> lifecycleState=INSTALLED, lifecycleSubState=ASSIGNED", "\u00a76.3 C1, \u00a75.5"],
            ["DEVICE_INSTALLED (ownership)", "PATCH /resource/<id> customerId, serviceId, place", "\u00a76.3 C4, \u00a77.4 T2"],
            ["DEVICE_RELEASED", "POST /resourceReservation/unreserveResources", "\u00a78.2"],
        ],
    )
    doc.add_paragraph(
        "Intermediate events (LOADED_TO_VAN, IN_TRANSIT, ON_SITE) update only the Tracking Store and "
        "task_device_assignments; surfaced to UIM lazily as resourceCharacteristic (e.g. currentLocation) if the tenant requires."
    )
    h(doc, "16.8 Benefits", 13)
    for n in [
        "Real-time visibility \u2013 device movement and technician location live on a map/dashboard (L4).",
        "Improved SLA adherence \u2013 in-transit/on-site events feed SLA tracking (\u00a714).",
        "Asset traceability \u2013 full movement timeline per device, correlated with the \u00a713 audit trail.",
        "Loss prevention \u2013 detect devices that left the warehouse but were never installed or released.",
    ]:
        doc.add_paragraph(n, style="List Bullet")

    OUT.parent.mkdir(parents=True, exist_ok=True)
    doc.save(OUT)
    print(f"Wrote {OUT}")


if __name__ == "__main__":
    main()
