package com.wfm.inventorystub.web;

import com.wfm.inventorystub.domain.ResourceEntity;
import com.wfm.inventorystub.dto.ClearFaultRequest;
import com.wfm.inventorystub.dto.DispositionRequest;
import com.wfm.inventorystub.dto.FaultHistoryDto;
import com.wfm.inventorystub.dto.NearbyResourceDto;
import com.wfm.inventorystub.dto.ReplaceResourceRequest;
import com.wfm.inventorystub.dto.ReplacementResultDto;
import com.wfm.inventorystub.dto.ReportFaultRequest;
import com.wfm.inventorystub.dto.ResourceDto;
import com.wfm.inventorystub.service.FaultReplacementService;
import com.wfm.inventorystub.service.InventoryService;
import com.wfm.inventorystub.service.NearbyCriteria;
import com.wfm.inventorystub.service.ResourceMapper;
import com.wfm.inventorystub.service.SearchCriteria;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Emulates the Oracle UIM v4 resource endpoints used by WFM Backend:
 * /physicalDevice, /equipment, /logicalDevice and the generic /resource, plus the faulty-device
 * replacement workflow (installed-device search → reportFault → replace → lifecycle → disposition).
 */
@RestController
@RequestMapping("${uim.api.base-path}")
@Tag(name = "UIM Resources",
        description = "Search, read and update inventory resources, and run the faulty-device "
                + "replacement workflow")
public class ResourceController {

    private final InventoryService inventoryService;
    private final FaultReplacementService faultService;
    private final ResourceMapper mapper;

    public ResourceController(InventoryService inventoryService, FaultReplacementService faultService,
                              ResourceMapper mapper) {
        this.inventoryService = inventoryService;
        this.faultService = faultService;
        this.mapper = mapper;
    }

    // ----------------------------------------------------------------------
    // Physical devices (S1, S5, C1, A1)
    // ----------------------------------------------------------------------
    @GetMapping("/physicalDevice")
    @Operation(summary = "Search physical devices (UIM S1)",
            description = "Primary device search used by WFM Backend's /inventory/devices/search. "
                    + "Filters PhysicalDevice resources by part number, serial number and availability "
                    + "(typically resourceStatus=Available and lifecycleSubState=UNASSIGNED for warehouse "
                    + "stock). Supports location scoping via networkLocation and the stockLocation "
                    + "characteristic, device identity via serialNumber / macId / assetTag, and "
                    + "make/model filters (manufacturer and modelNumber match on substring). "
                    + "faultStatus=NONE excludes devices with an open fault when picking a replacement. "
                    + "Total match count is returned in the X-TOTAL-COUNT header.")
    public ResponseEntity<List<ResourceDto>> searchPhysicalDevices(
            @RequestParam(required = false) String partNumber,
            @RequestParam(required = false) String serialNumber,
            @RequestParam(required = false) String resourceStatus,
            @RequestParam(required = false) String lifecycleState,
            @RequestParam(required = false) String lifecycleSubState,
            @RequestParam(required = false) String networkLocation,
            @RequestParam(name = "resourceCharacteristic.stockLocation", required = false) String stockLocation,
            @RequestParam(required = false) String city,
            @RequestParam(required = false) String macId,
            @RequestParam(required = false) String assetTag,
            @RequestParam(required = false) String manufacturer,
            @RequestParam(required = false) String modelNumber,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String faultStatus,
            @RequestParam(defaultValue = "200") int limit,
            @RequestParam(defaultValue = "0") int offset) {
        return list(SearchCriteria.builder()
                .type("PhysicalDevice")
                .partNumber(partNumber)
                .serialNumber(serialNumber)
                .resourceStatus(resourceStatus)
                .lifecycleState(lifecycleState)
                .lifecycleSubState(lifecycleSubState)
                .networkLocation(networkLocation)
                .stockLocation(stockLocation)
                .city(city)
                .macId(macId)
                .assetTag(assetTag)
                .manufacturer(manufacturer)
                .modelNumber(modelNumber)
                .category(category)
                .faultStatus(faultStatus)
                .limit(limit)
                .offset(offset)
                .build());
    }

    @GetMapping("/physicalDevice/{id}")
    @Operation(summary = "Get a physical device by id (UIM S5)",
            description = "Looks up a single PhysicalDevice by its UIM resource id (e.g. 4-1650004). "
                    + "Used for direct part-id lookups and as the availability pre-check (UIM A1) before "
                    + "reserving. Returns 404 if the resource does not exist.")
    public ResourceDto getPhysicalDevice(@PathVariable String id) {
        return mapper.toDto(inventoryService.getById(id));
    }

    @PatchMapping("/physicalDevice/{id}")
    @Operation(summary = "Update a physical device (UIM C1 — install/consume, or a faulty-device update)",
            description = "Applies a merge-patch to a PhysicalDevice. The canonical install use is "
                    + "lifecycleState=INSTALLED and lifecycleSubState=ASSIGNED. Also accepts ownership fields "
                    + "(customerId, serviceId, place), resourceCharacteristic updates, and fault attributes "
                    + "(faultStatus, faultCode, faultSeverity, and the related fault fields, including when "
                    + "sent as resource characteristics). A faultStatus change derives resourceStatus "
                    + "(Available stock becomes Alarm; Alarm returns to Available when cleared; an in-service "
                    + "device stays Installed) and appends a fault-history event with source PATCH. "
                    + "Returns the updated resource with an incremented resourceVersion. Unknown id is 404; "
                    + "an unknown faultStatus or faultSeverity, or a missing faultCode when marking FAULTY, "
                    + "is 400; marking a terminal lifecycle state faulty is 409.")
    public ResourceDto patchPhysicalDevice(@PathVariable String id, @RequestBody Map<String, Object> body) {
        return mapper.toDto(inventoryService.patch(id, body));
    }

    // ----------------------------------------------------------------------
    // Equipment (S2, S6)
    // ----------------------------------------------------------------------
    @GetMapping("/equipment")
    @Operation(summary = "Search equipment (UIM S2 / S6 location-scoped)",
            description = "Searches Equipment resources (e.g. fiber cable drums) by part number and serial "
                    + "number (UIM S2). Doubles as the location-scoped search (UIM S6) when filtering by "
                    + "networkLocation or the stockLocation characteristic to find stock at a specific "
                    + "warehouse, regional store or technician van. Total count in the X-TOTAL-COUNT header.")
    public ResponseEntity<List<ResourceDto>> searchEquipment(
            @RequestParam(required = false) String partNumber,
            @RequestParam(required = false) String serialNumber,
            @RequestParam(required = false) String resourceStatus,
            @RequestParam(required = false) String lifecycleState,
            @RequestParam(required = false) String lifecycleSubState,
            @RequestParam(required = false) String networkLocation,
            @RequestParam(name = "resourceCharacteristic.stockLocation", required = false) String stockLocation,
            @RequestParam(required = false) String assetTag,
            @RequestParam(required = false) String manufacturer,
            @RequestParam(required = false) String modelNumber,
            @RequestParam(required = false) String faultStatus,
            @RequestParam(defaultValue = "200") int limit,
            @RequestParam(defaultValue = "0") int offset) {
        return list(SearchCriteria.builder()
                .type("Equipment")
                .partNumber(partNumber)
                .serialNumber(serialNumber)
                .resourceStatus(resourceStatus)
                .lifecycleState(lifecycleState)
                .lifecycleSubState(lifecycleSubState)
                .networkLocation(networkLocation)
                .stockLocation(stockLocation)
                .assetTag(assetTag)
                .manufacturer(manufacturer)
                .modelNumber(modelNumber)
                .faultStatus(faultStatus)
                .limit(limit)
                .offset(offset)
                .build());
    }

    @GetMapping("/equipment/{id}")
    @Operation(summary = "Get equipment by id",
            description = "Looks up a single Equipment resource by its UIM resource id. Returns 404 if the "
                    + "resource does not exist.")
    public ResourceDto getEquipment(@PathVariable String id) {
        return mapper.toDto(inventoryService.getById(id));
    }

    @PatchMapping("/equipment/{id}")
    @Operation(summary = "Update equipment",
            description = "Applies a merge-patch to an Equipment resource — lifecycle transitions, ownership "
                    + "fields, a resourceCharacteristic.availableQuantity decrement when a consumable "
                    + "(e.g. cable) is partially used, or fault attributes (faultStatus and the related "
                    + "fault fields). A faultStatus change derives resourceStatus and appends a fault-history "
                    + "event with source PATCH. Unknown id is 404; invalid fault fields are 400; marking a "
                    + "terminal lifecycle state faulty is 409.")
    public ResourceDto patchEquipment(@PathVariable String id, @RequestBody Map<String, Object> body) {
        return mapper.toDto(inventoryService.patch(id, body));
    }

    // ----------------------------------------------------------------------
    // Logical devices (S3)
    // ----------------------------------------------------------------------
    @GetMapping("/logicalDevice")
    @Operation(summary = "Search logical devices (UIM S3)",
            description = "Searches LogicalDevice resources by part number and availability. Logical devices "
                    + "represent non-physical inventory (e.g. VLAN profiles) that can still be reserved and "
                    + "assigned to a work order. Total count in the X-TOTAL-COUNT header.")
    public ResponseEntity<List<ResourceDto>> searchLogicalDevices(
            @RequestParam(required = false) String partNumber,
            @RequestParam(required = false) String resourceStatus,
            @RequestParam(required = false) String lifecycleState,
            @RequestParam(required = false) String lifecycleSubState,
            @RequestParam(required = false) String faultStatus,
            @RequestParam(defaultValue = "200") int limit,
            @RequestParam(defaultValue = "0") int offset) {
        return list(SearchCriteria.builder()
                .type("LogicalDevice")
                .partNumber(partNumber)
                .resourceStatus(resourceStatus)
                .lifecycleState(lifecycleState)
                .lifecycleSubState(lifecycleSubState)
                .faultStatus(faultStatus)
                .limit(limit)
                .offset(offset)
                .build());
    }

    @GetMapping("/logicalDevice/{id}")
    @Operation(summary = "Get a logical device by id",
            description = "Looks up a single LogicalDevice by its UIM resource id. Returns 404 if the resource "
                    + "does not exist.")
    public ResourceDto getLogicalDevice(@PathVariable String id) {
        return mapper.toDto(inventoryService.getById(id));
    }

    @PatchMapping("/logicalDevice/{id}")
    @Operation(summary = "Update a logical device",
            description = "Applies a merge-patch to a LogicalDevice resource — lifecycle transitions, "
                    + "ownership/service association fields, and fault attributes (faultStatus and the "
                    + "related fault fields). A faultStatus change derives resourceStatus and appends a "
                    + "fault-history event with source PATCH. Unknown id is 404; invalid fault fields are "
                    + "400; marking a terminal lifecycle state faulty is 409.")
    public ResourceDto patchLogicalDevice(@PathVariable String id, @RequestBody Map<String, Object> body) {
        return mapper.toDto(inventoryService.patch(id, body));
    }

    // ----------------------------------------------------------------------
    // Generic resource (S4, S5, A1, C3, C4, T1, T2, T3)
    // ----------------------------------------------------------------------
    @GetMapping("/resource")
    @Operation(summary = "Generic resource search (UIM S4)",
            description = "Type-agnostic search across any resource @type (PhysicalDevice, Equipment, "
                    + "LogicalDevice, PhysicalConnector, ...). Supports custom characteristic filters such as "
                    + "resourceCharacteristic.partNumber and resourceCharacteristic.stockLocation, plus free-text "
                    + "matching via q (part number, serial, name or id). Use when the resource type is unknown or "
                    + "when filtering by a scanned characteristic. Total count in the X-TOTAL-COUNT header.")
    public ResponseEntity<List<ResourceDto>> searchResources(
            @RequestParam(name = "@type", required = false) String type,
            @RequestParam(name = "resourceCharacteristic.partNumber", required = false) String charPartNumber,
            @RequestParam(name = "resourceCharacteristic.stockLocation", required = false) String stockLocation,
            @RequestParam(required = false) String partNumber,
            @RequestParam(required = false) String serialNumber,
            @RequestParam(required = false) String resourceStatus,
            @RequestParam(required = false) String lifecycleState,
            @RequestParam(required = false) String lifecycleSubState,
            @RequestParam(required = false) String networkLocation,
            @RequestParam(required = false) String name,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String city,
            @RequestParam(required = false) String macId,
            @RequestParam(required = false) String assetTag,
            @RequestParam(required = false) String manufacturer,
            @RequestParam(required = false) String modelNumber,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String equipmentType,
            @RequestParam(required = false) String faultStatus,
            @RequestParam(required = false) String place,
            @RequestParam(required = false) String customerId,
            @RequestParam(required = false) String serviceId,
            @RequestParam(defaultValue = "200") int limit,
            @RequestParam(defaultValue = "0") int offset) {
        String effectivePartNumber = partNumber != null ? partNumber : charPartNumber;
        return list(deviceCriteria(type, effectivePartNumber, serialNumber, resourceStatus, lifecycleState,
                lifecycleSubState, networkLocation, stockLocation, name, q, city, macId, assetTag,
                manufacturer, modelNumber, category, equipmentType, faultStatus, place, customerId,
                serviceId, false, limit, offset));
    }

    @GetMapping("/resource/installed")
    @Operation(summary = "Search installed (in-service) devices — faulty-device replacement entry point",
            description = "Finds devices currently in service at a customer premise, i.e. "
                    + "resourceStatus=Installed or lifecycleState=INSTALLED. This is the first step of the "
                    + "replacement flow: locate the device to be swapped from whatever the caller has at hand "
                    + "— serialNumber, macId (separators ignored), assetTag, make/model (manufacturer, "
                    + "modelNumber — substring match), location (networkLocation, place, city or the "
                    + "stockLocation characteristic), customerId / serviceId, lifecycleState, or free-text q. "
                    + "Devices reported faulty stay in these results with lifecycleState=FAULTY; narrow with "
                    + "faultStatus=FAULTY or faultStatus=NONE. Pass installedOnly=false to search the same "
                    + "filters across all lifecycle states. Total count in the X-TOTAL-COUNT header.")
    public ResponseEntity<List<ResourceDto>> searchInstalledDevices(
            @RequestParam(name = "@type", required = false) String type,
            @RequestParam(required = false) String partNumber,
            @RequestParam(required = false) String serialNumber,
            @RequestParam(required = false) String macId,
            @RequestParam(required = false) String assetTag,
            @RequestParam(required = false) String manufacturer,
            @RequestParam(required = false) String modelNumber,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String equipmentType,
            @RequestParam(required = false) String networkLocation,
            @RequestParam(name = "resourceCharacteristic.stockLocation", required = false) String stockLocation,
            @RequestParam(required = false) String place,
            @RequestParam(required = false) String city,
            @RequestParam(required = false) String lifecycleState,
            @RequestParam(required = false) String lifecycleSubState,
            @RequestParam(required = false) String resourceStatus,
            @RequestParam(required = false) String faultStatus,
            @RequestParam(required = false) String customerId,
            @RequestParam(required = false) String serviceId,
            @RequestParam(required = false) String name,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "true") boolean installedOnly,
            @RequestParam(defaultValue = "200") int limit,
            @RequestParam(defaultValue = "0") int offset) {
        return list(deviceCriteria(type, partNumber, serialNumber, resourceStatus, lifecycleState,
                lifecycleSubState, networkLocation, stockLocation, name, q, city, macId, assetTag,
                manufacturer, modelNumber, category, equipmentType, faultStatus, place, customerId,
                serviceId, installedOnly, limit, offset));
    }

    @GetMapping("/resource/{id}")
    @Operation(summary = "Get a resource by id, optionally expanding relationships (UIM S5 / T1)",
            description = "Reads any resource by its UIM id regardless of @type. Serves both the availability "
                    + "pre-check (UIM A1) and asset-tracking read (UIM T1): pass expand "
                    + "(e.g. resourceRelationship.PARENT,resourceRelationship.ASSOCIATES) and depth to request "
                    + "related entities. The expand/depth parameters are accepted for API compatibility. "
                    + "Returns 404 if the resource does not exist.")
    public ResourceDto getResource(@PathVariable String id,
                                   @RequestParam(required = false) String expand,
                                   @RequestParam(required = false) Integer depth) {
        return mapper.toDto(inventoryService.getById(id));
    }

    @PatchMapping("/resource/{id}")
    @Operation(summary = "Update a resource: lifecycle, ownership, stock quantity (UIM C3/C4/T2/T3)",
            description = "Generic merge-patch for any resource @type. Covers consumable stock reduction "
                    + "(C3 — resourceCharacteristic.availableQuantity), asset ownership/association "
                    + "(C4/T2 — customerId, serviceId, place), asset identity (assetTag, macId, ipAddress), "
                    + "lifecycle transitions (T3 — lifecycleState=INSTALLED, or the replacement-flow states "
                    + "FAULTY / PENDING_RETURN / RETURNED / IN_REPAIR / REPAIRED / SCRAPPED) and fault "
                    + "attributes (faultStatus, faultCode, faultSeverity, faultReason, and the related fault "
                    + "fields, as top-level keys or resource characteristics). A lifecycleState change is "
                    + "appended to the resource's fault history with source F4/PATCH (pass actor to attribute "
                    + "it). When faultStatus changes, resourceStatus is derived — Available stock becomes "
                    + "Alarm, Alarm returns to Available when the fault is cleared, and an in-service device "
                    + "stays Installed — and a FAULT_REPORTED or FAULT_CLEARED event is written with source "
                    + "PATCH. Unknown tenant-specific lifecycle states are still accepted, but SCRAPPED and "
                    + "END_OF_LIFE are terminal: a move out of them, or marking them faulty, returns 409. "
                    + "Unknown faultStatus or faultSeverity, or a missing faultCode when first marking "
                    + "FAULTY, returns 400. Replacement and disposition fields stay on their dedicated "
                    + "endpoints and are rejected here with 400. An unknown id is 404. Returns the updated "
                    + "resource with an incremented resourceVersion.")
    public ResourceDto patchResource(@PathVariable String id, @RequestBody Map<String, Object> body) {
        return mapper.toDto(inventoryService.patch(id, body));
    }

    // ----------------------------------------------------------------------
    // Location-scoped search — devices near a point (task / technician location)
    // ----------------------------------------------------------------------
    @GetMapping("/resource/nearby")
    @Operation(summary = "Find devices near a location (place-based geo search)",
            description = "Returns resources whose assigned place falls within radiusKm of the given "
                    + "lat/lng, ordered by ascending great-circle distance. The origin is typically a "
                    + "task's service location or a technician's base/current location. Optional filters: "
                    + "@type (PhysicalDevice, Equipment, ...), resourceStatus (e.g. Available) and "
                    + "countryCode (ISO alpha-2). Each item carries the resolved place and distanceKm. "
                    + "Resources without a place, or a place lacking coordinates, are skipped. Total count "
                    + "in the X-TOTAL-COUNT header.")
    public ResponseEntity<List<NearbyResourceDto>> searchNearby(
            @RequestParam double lat,
            @RequestParam double lng,
            @RequestParam(defaultValue = "50") double radiusKm,
            @RequestParam(name = "@type", required = false) String type,
            @RequestParam(required = false) String resourceStatus,
            @RequestParam(required = false) String countryCode,
            @RequestParam(defaultValue = "200") int limit) {
        List<InventoryService.NearbyMatch> matches = inventoryService.searchNearby(
                new NearbyCriteria(lat, lng, radiusKm, type, resourceStatus, countryCode, limit));
        List<NearbyResourceDto> items = matches.stream()
                .map(m -> new NearbyResourceDto(
                        Math.round(m.distanceKm() * 1000.0) / 1000.0,
                        mapper.toDto(m.place()),
                        mapper.toDto(m.resource())))
                .toList();
        return ResponseEntity.ok()
                .header("X-TOTAL-COUNT", String.valueOf(items.size()))
                .header(HttpHeaders.CONTENT_TYPE, "application/json")
                .body(items);
    }

    // ----------------------------------------------------------------------
    // Faulty-device replacement workflow
    // ----------------------------------------------------------------------
    @PostMapping("/resource/{id}/reportFault")
    @Operation(summary = "Report a fault against a device",
            description = "Raises a fault on an in-service or in-stock device: sets faultStatus=FAULTY, "
                    + "lifecycleState=FAULTY, stores the fault code/severity/description/ticket and appends a "
                    + "FAULT_REPORTED entry to the device's fault history. faultCode is required; severity "
                    + "defaults to MAJOR and must be CRITICAL | MAJOR | MINOR | WARNING. An installed device "
                    + "keeps resourceStatus=Installed (it is still at the customer premise); faulty warehouse "
                    + "stock flips from Available to Alarm so it cannot be reserved. Returns 404 for an unknown "
                    + "resource, 409 if a fault is already open on it.")
    public ResourceDto reportFault(@PathVariable String id, @Valid @RequestBody ReportFaultRequest request) {
        return mapper.toDto(faultService.reportFault(id, request));
    }

    @PostMapping("/resource/{id}/clearFault")
    @Operation(summary = "Clear an open fault (fixed in place, no swap)",
            description = "Closes the open fault: faultStatus=NONE, records who cleared it and appends a "
                    + "FAULT_CLEARED entry. The lifecycleState returns to INSTALLED for a device still in "
                    + "service, or UNAVAILABLE for warehouse stock (override with lifecycleState in the body); "
                    + "resourceStatus=Alarm reverts to Available. The last fault code and severity are kept for "
                    + "history. Body is optional. Returns 404 for an unknown resource, 409 if no fault is open.")
    public ResourceDto clearFault(@PathVariable String id,
                                  @Valid @RequestBody(required = false) ClearFaultRequest request) {
        return mapper.toDto(faultService.clearFault(id, request));
    }

    @GetMapping("/resource/{id}/faultHistory")
    @Operation(summary = "Read a device's fault / replacement / disposition timeline",
            description = "Returns the device's current fault, replacement link and disposition together with "
                    + "every recorded event (FAULT_REPORTED, FAULT_CLEARED, REPLACED, REPLACEMENT_INSTALLED, "
                    + "DISPOSITION_RECORDED, LIFECYCLE_CHANGED), newest first. Returns 404 if the resource does "
                    + "not exist; an empty events list for a device that has never faulted.")
    public FaultHistoryDto faultHistory(@PathVariable String id) {
        return mapper.toFaultHistoryDto(inventoryService.getById(id), faultService.faultHistory(id));
    }

    @PostMapping("/resource/{id}/replace")
    @Operation(summary = "Replace a faulty device with a spare",
            description = "Swaps the faulty device ({id}) for replacementResourceId. The replacement goes "
                    + "resourceStatus=Installed / lifecycleState=INSTALLED / lifecycleSubState=ASSIGNED and "
                    + "inherits customerId, serviceId, place and networkLocation (disable with "
                    + "transferOwnership=false); the faulty device is withdrawn to resourceStatus=Suspended and "
                    + "lifecycleState=PENDING_RETURN awaiting its disposition. Both sides are linked "
                    + "(replacedByResourceId / replacesResourceId) and both get a history entry. "
                    + "Returns 404 if either resource is unknown, 400 if replacementResourceId is missing, equal "
                    + "to {id}, or the faulty device has no open fault and no reason was given, and 409 if the "
                    + "device was already replaced or the spare is not eligible (not Available/Reserved, itself "
                    + "faulty, already used, or a different @type/category).")
    public ReplacementResultDto replace(@PathVariable String id,
                                        @Valid @RequestBody ReplaceResourceRequest request) {
        FaultReplacementService.ReplacementOutcome outcome = faultService.replace(id, request);
        return new ReplacementResultDto(
                mapper.toDto(outcome.replaced()),
                mapper.toDto(outcome.replacement()),
                outcome.replacedAt(),
                outcome.reason(),
                outcome.workOrderId(),
                outcome.taskId());
    }

    @PostMapping("/resource/{id}/disposition")
    @Operation(summary = "Record the disposition of a recovered faulty device (RMA / repair / scrap / restock)",
            description = "Records what happens to the recovered device and moves its lifecycle accordingly: "
                    + "RMA and RETURN_TO_VENDOR → RETURNED, REPAIR → IN_REPAIR, SCRAP → SCRAPPED, "
                    + "RESTOCK → UNAVAILABLE with resourceStatus=Available and the fault cleared. Captures "
                    + "rmaNumber, vendor, carrier, trackingNumber, location and notes, and appends a "
                    + "DISPOSITION_RECORDED entry. Status defaults to COMPLETED for SCRAP/RESTOCK, IN_TRANSIT "
                    + "when a trackingNumber is supplied, otherwise PENDING. Returns 404 for an unknown "
                    + "resource, 400 for an unknown action/status or a missing rmaNumber on an RMA, and 409 if "
                    + "the device is still in service or already in a terminal lifecycle state under a "
                    + "different action.")
    public ResourceDto recordDisposition(@PathVariable String id,
                                         @Valid @RequestBody DispositionRequest request) {
        return mapper.toDto(faultService.recordDisposition(id, request));
    }

    private SearchCriteria deviceCriteria(String type, String partNumber, String serialNumber,
                                          String resourceStatus, String lifecycleState, String lifecycleSubState,
                                          String networkLocation, String stockLocation, String name, String q,
                                          String city, String macId, String assetTag, String manufacturer,
                                          String modelNumber, String category, String equipmentType,
                                          String faultStatus, String place, String customerId, String serviceId,
                                          boolean installedOnly, int limit, int offset) {
        return SearchCriteria.builder()
                .type(type)
                .partNumber(partNumber)
                .serialNumber(serialNumber)
                .resourceStatus(resourceStatus)
                .lifecycleState(lifecycleState)
                .lifecycleSubState(lifecycleSubState)
                .networkLocation(networkLocation)
                .stockLocation(stockLocation)
                .name(name)
                .q(q)
                .city(city)
                .macId(macId)
                .assetTag(assetTag)
                .manufacturer(manufacturer)
                .modelNumber(modelNumber)
                .category(category)
                .equipmentType(equipmentType)
                .faultStatus(faultStatus)
                .place(place)
                .customerId(customerId)
                .serviceId(serviceId)
                .installedOnly(installedOnly)
                .limit(limit)
                .offset(offset)
                .build();
    }

    private ResponseEntity<List<ResourceDto>> list(SearchCriteria criteria) {
        long total = inventoryService.countMatches(criteria);
        List<ResourceEntity> page = inventoryService.search(criteria);
        List<ResourceDto> items = page.stream().map(mapper::toDto).toList();
        return ResponseEntity.ok()
                .header("X-TOTAL-COUNT", String.valueOf(total))
                .header(HttpHeaders.CONTENT_TYPE, "application/json")
                .body(items);
    }
}
