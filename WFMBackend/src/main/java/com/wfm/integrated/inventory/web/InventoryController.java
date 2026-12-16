package com.wfm.integrated.inventory.web;

import com.wfm.integrated.inventory.AssetCustodyService;
import com.wfm.integrated.inventory.AssetInventorySyncService;
import com.wfm.integrated.inventory.AssetReservationService;
import com.wfm.integrated.inventory.InventoryResource;
import com.wfm.integrated.inventory.InventorySearchQuery;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class InventoryController {

    private final AssetReservationService assetReservationService;
    private final AssetCustodyService assetCustodyService;
    private final AssetInventorySyncService assetInventorySyncService;

    public InventoryController(
            AssetReservationService assetReservationService,
            AssetCustodyService assetCustodyService,
            AssetInventorySyncService assetInventorySyncService) {
        this.assetReservationService = assetReservationService;
        this.assetCustodyService = assetCustodyService;
        this.assetInventorySyncService = assetInventorySyncService;
    }

    /** Mobile/WFMApp use this to hide reserve UI when provider=noop. */
    @GetMapping("/api/v1/inventory/provider")
    public Map<String, Object> provider() {
        return assetReservationService.providerInfo();
    }

    @GetMapping("/api/v1/inventory/devices/search")
    public Map<String, Object> search(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String partNumber,
            @RequestParam(required = false) String serialNumber,
            @RequestParam(required = false) String resourceId,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String location,
            @RequestParam(defaultValue = "true") boolean availableOnly,
            @RequestParam(defaultValue = "20") int limit,
            @RequestParam(defaultValue = "0") int offset) {
        List<InventoryResource> results =
                assetReservationService.search(
                        new InventorySearchQuery(
                                q,
                                partNumber,
                                serialNumber,
                                resourceId,
                                type,
                                location,
                                availableOnly,
                                limit,
                                offset));
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("devices", results);
        body.put("count", results.size());
        return body;
    }

    @PostMapping("/task-instances/{taskId}/assets/reserve")
    public Map<String, Object> reserve(
            @PathVariable String taskId,
            @RequestBody Map<String, Object> body,
            @RequestParam(defaultValue = "default") String tenant_id) {
        String tenant = str(body, "tenant_id", "tenantId");
        if (tenant == null || tenant.isBlank()) {
            tenant = tenant_id;
        }
        Integer qty = null;
        Object q = body.get("quantity");
        if (q instanceof Number n) {
            qty = n.intValue();
        }
        return assetReservationService.reserve(
                taskId,
                tenant,
                str(body, "external_resource_id", "resourceId", "externalResourceId"),
                str(body, "resource_type", "resourceType"),
                str(body, "part_number", "partNumber"),
                str(body, "serial_number", "serialNumber"),
                str(body, "collection_location", "stockLocation", "collectionLocation"),
                qty);
    }

    /** Design-doc alias used by some clients. */
    @PostMapping("/api/v1/inventory/tasks/{taskId}/devices")
    public Map<String, Object> reserveAlias(
            @PathVariable String taskId, @RequestBody Map<String, Object> body) {
        return reserve(taskId, body, "default");
    }

    @GetMapping("/task-instances/{taskId}/assets")
    public Map<String, Object> listAssets(@PathVariable String taskId) {
        List<Map<String, Object>> assets = assetReservationService.listAssets(taskId);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("assets", assets);
        body.put("count", assets.size());
        return body;
    }

    @PostMapping("/task-instances/{taskId}/assets/{reservationId}/unreserve")
    public Map<String, Object> unreserve(
            @PathVariable String taskId,
            @PathVariable String reservationId,
            @RequestParam(defaultValue = "default") String tenant_id) {
        return assetReservationService.unreserve(taskId, tenant_id, reservationId);
    }

    /**
     * Record custody lifecycle: issued | collected | returned | installed | unavailable | faulty_returned.
     * Body: event_type, serial_number?, location?, notes?, actor?, suggest_reschedule?
     */
    @PostMapping("/task-instances/{taskId}/assets/{reservationId}/custody")
    public Map<String, Object> custody(
            @PathVariable String taskId,
            @PathVariable String reservationId,
            @RequestBody Map<String, Object> body,
            @RequestParam(defaultValue = "default") String tenant_id) {
        String tenant = str(body, "tenant_id", "tenantId");
        if (tenant == null || tenant.isBlank()) {
            tenant = tenant_id;
        }
        boolean suggestReschedule =
                Boolean.TRUE.equals(body.get("suggest_reschedule"))
                        || Boolean.TRUE.equals(body.get("suggestReschedule"));
        return assetCustodyService.recordEvent(
                taskId,
                tenant,
                reservationId,
                str(body, "event_type", "eventType"),
                str(body, "serial_number", "serialNumber"),
                str(body, "location"),
                str(body, "notes"),
                str(body, "actor"),
                suggestReschedule);
    }

    /**
     * Record recovery of on-site faulty CPE/ONT (equipment replacement). Creates a synthetic
     * reservation line with custody {@code faulty_returned}.
     * Body: serial_number (required), part_number?, location?, notes?, actor?
     */
    @PostMapping("/task-instances/{taskId}/assets/faulty-return")
    public Map<String, Object> faultyReturn(
            @PathVariable String taskId,
            @RequestBody Map<String, Object> body,
            @RequestParam(defaultValue = "default") String tenant_id) {
        String tenant = str(body, "tenant_id", "tenantId");
        if (tenant == null || tenant.isBlank()) {
            tenant = tenant_id;
        }
        return assetCustodyService.recordFaultyReturn(
                taskId,
                tenant,
                str(body, "serial_number", "serialNumber"),
                str(body, "part_number", "partNumber"),
                str(body, "location"),
                str(body, "notes"),
                str(body, "actor"));
    }

    /** Design-doc alias: confirm / collect device at pickup. */
    @PostMapping("/api/v1/inventory/tasks/{taskId}/devices/{reservationId}/confirm")
    public Map<String, Object> confirmAlias(
            @PathVariable String taskId,
            @PathVariable String reservationId,
            @RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> payload = body != null ? new LinkedHashMap<>(body) : new LinkedHashMap<>();
        if (!payload.containsKey("event_type") && !payload.containsKey("eventType")) {
            payload.put("event_type", "collected");
        }
        return custody(taskId, reservationId, payload, "default");
    }

    @GetMapping("/task-instances/{taskId}/assets/custody-events")
    public Map<String, Object> listCustodyEvents(@PathVariable String taskId) {
        List<Map<String, Object>> events = assetCustodyService.listEvents(taskId);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("events", events);
        body.put("count", events.size());
        return body;
    }

    @GetMapping("/task-instances/{taskId}/assets/{reservationId}/custody-events")
    public Map<String, Object> listReservationCustodyEvents(
            @PathVariable String taskId, @PathVariable String reservationId) {
        List<Map<String, Object>> events =
                assetCustodyService.listEventsForReservation(reservationId);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("events", events);
        body.put("count", events.size());
        return body;
    }

    /** Recent reservations across tasks (WFMApp inventory live panel). */
    @GetMapping("/api/v1/inventory/reservations")
    public Map<String, Object> listRecentReservations(
            @RequestParam(defaultValue = "50") int limit) {
        List<Map<String, Object>> reservations =
                assetInventorySyncService.listRecentReservations(limit);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("reservations", reservations);
        body.put("count", reservations.size());
        body.putAll(assetReservationService.providerInfo());
        return body;
    }

    /** Retry failed inventory consume/return sync for a task. */
    @PostMapping("/task-instances/{taskId}/inventory-sync/retry")
    public Map<String, Object> retryInventorySync(
            @PathVariable String taskId,
            @RequestParam(defaultValue = "default") String tenant_id) {
        Map<String, Object> summary = assetInventorySyncService.retrySync(taskId, tenant_id);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("inventory_sync", summary);
        return body;
    }

    private static String str(Map<String, Object> body, String... keys) {
        if (body == null) {
            return null;
        }
        for (String key : keys) {
            Object v = body.get(key);
            if (v != null && !String.valueOf(v).isBlank()) {
                return String.valueOf(v);
            }
        }
        return null;
    }
}
