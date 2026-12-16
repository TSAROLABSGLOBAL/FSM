package com.wfm.integrated.process.service;

import com.wfm.integrated.common.exception.DownstreamServiceException;
import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.integration.inventory.InventoryStubClient;
import com.wfm.integrated.inventory.InventoryClient;
import com.wfm.integrated.inventory.InventoryConsumeRequest;
import com.wfm.integrated.inventory.domain.AssetReservationDocument;
import com.wfm.integrated.inventory.repository.AssetReservationRepository;
import com.wfm.integrated.integration.inventory.dto.ReplacementResultDto;
import com.wfm.integrated.integration.inventory.dto.ResourceCharacteristicDto;
import com.wfm.integrated.integration.inventory.dto.ResourceDto;
import com.wfm.integrated.integration.inventory.dto.ResourceSearchQuery;
import com.wfm.integrated.integration.inventory.dto.ResourceSearchResult;
import com.wfm.integrated.inventory.AssetCustodyService;
import com.wfm.integrated.process.domain.ProcessInstanceDocument;
import com.wfm.integrated.process.domain.TaskDeviceDocument;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.repository.ProcessInstanceRepository;
import com.wfm.integrated.process.repository.TaskDeviceRepository;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.TaskDeviceDto;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Drives the existing fiber equipment-replacement work order against the inventory stub:
 * read the installed device, search stock, reserve a spare, report the fault, confirm the swap,
 * and record disposition. Inventory failures are returned on the task; they do not fail the
 * work order or the unrelated reserve/install path.
 */
@Service
public class FaultReplacementFlowService {

    private static final Logger log = LoggerFactory.getLogger(FaultReplacementFlowService.class);

    static final List<String> STOCK_LOCATIONS =
            List.of("WAREHOUSE-CENTRAL", "REGIONAL-STORE-EAST", "VAN-123");

    private static final String OUTPUT_KEY = "fault_replacement";

    private final TaskInstanceRepository taskRepository;
    private final ProcessInstanceRepository processRepository;
    private final TaskDeviceRepository taskDeviceRepository;
    private final InventoryStubClient inventoryStubClient;
    private final ProcessService processService;
    private final AssetCustodyService assetCustodyService;
    private final AssetReservationRepository reservationRepository;
    private final InventoryClient inventoryClient;

    public FaultReplacementFlowService(
            TaskInstanceRepository taskRepository,
            ProcessInstanceRepository processRepository,
            TaskDeviceRepository taskDeviceRepository,
            InventoryStubClient inventoryStubClient,
            ProcessService processService,
            @Autowired(required = false) AssetCustodyService assetCustodyService,
            @Autowired(required = false) AssetReservationRepository reservationRepository,
            @Autowired(required = false) InventoryClient inventoryClient) {
        this.taskRepository = taskRepository;
        this.processRepository = processRepository;
        this.taskDeviceRepository = taskDeviceRepository;
        this.inventoryStubClient = inventoryStubClient;
        this.processService = processService;
        this.assetCustodyService = assetCustodyService;
        this.reservationRepository = reservationRepository;
        this.inventoryClient = inventoryClient;
    }

    /** Installed device on this work order, plus matching spares in each stock location. */
    public Map<String, Object> inspect(String taskId, String tenantId) {
        TaskInstanceDocument task = findTask(taskId, tenantId);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("taskId", task.getId());
        body.put("workOrderId", task.getOrderId());
        ResourceDto faulty = resolveFaultyDevice(task);
        if (faulty == null) {
            body.put("ok", false);
            body.put("code", "device_not_found");
            body.put("message", "No installed device on this work order");
            body.put("replacements", List.of());
            body.put("byLocation", Map.of());
            return body;
        }
        body.put("ok", true);
        body.put("faultyDevice", deviceView(faulty));
        body.put("assignedReplacement", assignedReplacement(task));
        body.put("technicianConfirmation", rememberedObject(task, "technicianConfirmation"));
        Map<String, Object> stock = searchStock(faulty.partNumber());
        body.putAll(stock);
        return body;
    }

    /**
     * Technician confirmation for the existing work order: the scanned old and new devices are
     * recorded, the spare is swapped in and consumed, and the recovered device is dispositioned.
     */
    @Transactional
    public Map<String, Object> technicianConfirm(String taskId, String tenantId, Map<String, Object> request) {
        TaskInstanceDocument task = findTask(taskId, tenantId);
        Map<String, Object> payload = request != null ? request : Map.of();
        String oldSerial = str(payload, "oldSerialNumber", "old_serial_number", "faultySerialNumber");
        String newSerial = str(payload, "newSerialNumber", "new_serial_number", "replacementSerialNumber");
        String actor = firstNonBlank(str(payload, "confirmedBy", "actor", "performedBy"), "technician");
        Map<String, Object> confirmRequest = new LinkedHashMap<>(payload);
        if (newSerial != null) {
            confirmRequest.put("replacementSerialNumber", newSerial);
        }
        confirmRequest.putIfAbsent("performedBy", actor);
        Map<String, Object> swapped = confirm(taskId, tenantId, confirmRequest);
        if (Boolean.FALSE.equals(swapped.get("ok"))) {
            return swapped;
        }
        Map<String, Object> settled = disposition(taskId, tenantId, confirmRequest);
        task = findTask(taskId, tenantId);
        String replacementId = firstNonBlank(
                str(payload, "replacementResourceId", "resourceId"),
                remembered(task, "replacementResourceId"),
                remembered(task, "reservedResourceId"));
        String consumeStatus = markReplacementConsumed(task, tenantId, replacementId, newSerial);
        String confirmationId = IdGenerator.newId();
        Map<String, Object> confirmation = new LinkedHashMap<>();
        confirmation.put("confirmationId", confirmationId);
        confirmation.put("confirmedAt", Instant.now().toString());
        confirmation.put("confirmedBy", actor);
        confirmation.put("workOrderId", task.getOrderId());
        confirmation.put("taskId", task.getId());
        confirmation.put("oldSerialNumber", oldSerial);
        confirmation.put("newSerialNumber", newSerial);
        confirmation.put("notes", str(payload, "notes"));
        confirmation.put("faultyDevice", swapped.get("faultyDevice"));
        confirmation.put("replacement", swapped.get("replacement"));
        confirmation.put("disposition", settled.get("disposition"));
        confirmation.put("inventoryStatus", consumeStatus);
        confirmation.put("swapStatus", swapped.get("status"));
        confirmation.put("dispositionStatus", settled.get("status"));
        remember(task, "technicianConfirmation", confirmation);
        appendConfirmation(task, confirmation);
        Map<String, Object> body = ok(task, "technician_confirmed");
        body.put("confirmation", confirmation);
        body.put("assignedReplacement", assignedReplacement(task));
        if (Boolean.FALSE.equals(settled.get("ok"))) {
            body.put("dispositionWarning", settled.get("message"));
        }
        return body;
    }

    /** Reserve the chosen spare with the existing task-device reservation API. */
    @Transactional
    public Map<String, Object> reserve(String taskId, String tenantId, Map<String, Object> request) {
        TaskInstanceDocument task = findTask(taskId, tenantId);
        String replacementId = str(request, "replacementResourceId", "resourceId", "inventoryDeviceId");
        if (replacementId == null) {
            return failure(task, "replacement_required", "replacementResourceId is required");
        }
        try {
            ResourceDto spare = inventoryStubClient.getResource(replacementId);
            if (spare == null) {
                return failure(task, "replacement_not_found", "Replacement device was not found");
            }
            if (!"Available".equalsIgnoreCase(spare.resourceStatus())
                    && !"Reserved".equalsIgnoreCase(spare.resourceStatus())) {
                return failure(
                        task,
                        "replacement_unavailable",
                        "Replacement " + replacementId + " is " + spare.resourceStatus());
            }
            processService.assignDevices(task.getId(), tenantId, List.of(toDeviceDto(spare)));
            Map<String, Object> body = ok(task, "reserved");
            body.put("replacement", deviceView(spare));
            remember(task, "reservedResourceId", replacementId);
            return body;
        } catch (DownstreamServiceException ex) {
            log.warn("Reserve replacement failed for task {}: {}", taskId, ex.getMessage());
            return failure(task, codeFor(ex), ex.getMessage());
        }
    }

    /** Report the work order's installed device faulty. A fault that is already open is kept. */
    @Transactional
    public Map<String, Object> reportFault(String taskId, String tenantId, Map<String, Object> request) {
        TaskInstanceDocument task = findTask(taskId, tenantId);
        ResourceDto faulty = resolveFaultyDevice(task);
        if (faulty == null) {
            return failure(task, "device_not_found", "No installed device on this work order");
        }
        if (isFaulty(faulty)) {
            Map<String, Object> body = ok(task, "already_faulty");
            body.put("faultyDevice", deviceView(faulty));
            return body;
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("faultCode", firstNonBlank(str(request, "faultCode"), "ONT-HW-FAIL"));
        payload.put("severity", firstNonBlank(str(request, "severity"), "MAJOR"));
        payload.put("description", str(request, "description", "faultReason"));
        payload.put("faultReason", str(request, "faultReason", "description"));
        payload.put("reportedBy", firstNonBlank(str(request, "reportedBy", "actor"), "technician"));
        payload.put("ticketId", str(request, "ticketId"));
        payload.put("workOrderId", task.getOrderId());
        payload.put("taskId", task.getBpmnTaskId() != null ? task.getBpmnTaskId() : task.getId());
        try {
            ResourceDto updated = inventoryStubClient.reportFault(faulty.id(), payload);
            Map<String, Object> body = ok(task, "fault_reported");
            body.put("faultyDevice", deviceView(updated != null ? updated : faulty));
            remember(task, "faultyResourceId", faulty.id());
            return body;
        } catch (DownstreamServiceException ex) {
            if (ex.getStatusCode() == 409) {
                Map<String, Object> body = ok(task, "already_faulty");
                body.put("faultyDevice", deviceView(faulty));
                return body;
            }
            log.warn("Report fault failed for task {}: {}", taskId, ex.getMessage());
            return failure(task, codeFor(ex), ex.getMessage());
        }
    }

    /**
     * Swap the installed device for the reserved spare and align both lifecycle states.
     * The spare must already be reserved on the task.
     */
    @Transactional
    public Map<String, Object> confirm(String taskId, String tenantId, Map<String, Object> request) {
        TaskInstanceDocument task = findTask(taskId, tenantId);
        ResourceDto faulty = resolveFaultyDevice(task);
        if (faulty == null) {
            return failure(task, "device_not_found", "No installed device on this work order");
        }
        String replacementId =
                firstNonBlank(
                        str(request, "replacementResourceId", "resourceId"),
                        remembered(task, "reservedResourceId"),
                        reservedOnTask(task));
        if (replacementId == null) {
            return failure(task, "replacement_required", "Reserve a replacement before confirming");
        }
        Map<String, Object> report = reportFault(taskId, tenantId, request != null ? request : Map.of());
        if (Boolean.FALSE.equals(report.get("ok"))) {
            return report;
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("replacementResourceId", replacementId);
        payload.put(
                "reason",
                firstNonBlank(str(request, "reason"), "Equipment replacement on " + task.getOrderId()));
        payload.put("performedBy", firstNonBlank(str(request, "performedBy", "actor"), "technician"));
        payload.put("workOrderId", task.getOrderId());
        payload.put("taskId", task.getBpmnTaskId() != null ? task.getBpmnTaskId() : task.getId());
        payload.put(
                "recoveredToLocation",
                firstNonBlank(str(request, "recoveredToLocation", "location"), "VAN-123"));
        payload.put("faultyLifecycleState", "PENDING_RETURN");
        if (str(request, "replacementSerialNumber", "newSerialNumber") != null) {
            payload.put("replacementSerialNumber", str(request, "replacementSerialNumber", "newSerialNumber"));
        }
        try {
            ReplacementResultDto result = inventoryStubClient.replaceResource(faulty.id(), payload);
            ResourceDto replaced =
                    result != null && result.replacedResource() != null ? result.replacedResource() : faulty;
            ResourceDto replacement = result != null ? result.replacementResource() : null;
            alignLocalSnapshots(task, replaced, replacement);
            Map<String, Object> body = ok(task, "replaced");
            body.put("faultyDevice", deviceView(replaced));
            if (replacement != null) {
                body.put("replacement", deviceView(replacement));
            }
            remember(task, "faultyResourceId", faulty.id());
            remember(task, "replacementResourceId", replacementId);
            remember(task, "replacedAt", Instant.now().toString());
            return body;
        } catch (DownstreamServiceException ex) {
            if (ex.getStatusCode() == 409) {
                Map<String, Object> body = ok(task, "already_replaced");
                body.put("message", ex.getMessage());
                return body;
            }
            log.warn("Confirm replacement failed for task {}: {}", taskId, ex.getMessage());
            return failure(task, codeFor(ex), ex.getMessage());
        }
    }

    /** Record RMA or another disposition for the recovered device, on the work order task. */
    @Transactional
    public Map<String, Object> disposition(String taskId, String tenantId, Map<String, Object> request) {
        TaskInstanceDocument task = findTask(taskId, tenantId);
        String faultyId =
                firstNonBlank(
                        str(request, "resourceId", "faultyResourceId"),
                        remembered(task, "faultyResourceId"));
        if (faultyId == null) {
            ResourceDto faulty = resolveFaultyDevice(task);
            faultyId = faulty != null ? faulty.id() : null;
        }
        if (faultyId == null) {
            return failure(task, "device_not_found", "No recovered device to disposition");
        }
        String action = firstNonBlank(str(request, "action", "disposition"), "RMA");
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("action", action);
        payload.put(
                "rmaNumber",
                firstNonBlank(str(request, "rmaNumber"), "RMA-" + firstNonBlank(task.getOrderId(), task.getId())));
        payload.put("vendor", str(request, "vendor"));
        payload.put("carrier", str(request, "carrier"));
        payload.put("trackingNumber", str(request, "trackingNumber"));
        payload.put("location", firstNonBlank(str(request, "location"), "WAREHOUSE-CENTRAL"));
        payload.put("notes", str(request, "notes"));
        payload.put("performedBy", firstNonBlank(str(request, "performedBy", "actor"), "warehouse-ops"));
        payload.put("status", str(request, "status"));
        try {
            ResourceDto updated = inventoryStubClient.recordDisposition(faultyId, payload);
            recordLocalFaultyReturn(task, tenantId, updated, request);
            Map<String, Object> body = ok(task, "disposition_recorded");
            body.put("faultyDevice", deviceView(updated));
            Map<String, Object> disposition = new LinkedHashMap<>();
            disposition.put("action", action);
            disposition.put("rmaNumber", payload.get("rmaNumber"));
            disposition.put("location", payload.get("location"));
            body.put("disposition", disposition);
            remember(task, "disposition", disposition);
            return body;
        } catch (DownstreamServiceException ex) {
            log.warn("Disposition failed for task {}: {}", taskId, ex.getMessage());
            return failure(task, codeFor(ex), ex.getMessage());
        }
    }

    private Map<String, Object> searchStock(String partNumber) {
        Map<String, List<Map<String, Object>>> byLocation = new LinkedHashMap<>();
        List<Map<String, Object>> all = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        for (String location : STOCK_LOCATIONS) {
            try {
                ResourceSearchQuery query =
                        ResourceSearchQuery.builder()
                                .type("PhysicalDevice")
                                .partNumber(partNumber)
                                .resourceStatus("Available")
                                .faultStatus("NONE")
                                .stockLocation(location)
                                .limit(20)
                                .build();
                ResourceSearchResult result = inventoryStubClient.searchResources(query);
                List<Map<String, Object>> views = new ArrayList<>();
                if (result != null && result.resources() != null) {
                    for (ResourceDto resource : result.resources()) {
                        Map<String, Object> view = deviceView(resource);
                        view.put("stockLocation", location);
                        views.add(view);
                        all.add(view);
                    }
                }
                byLocation.put(location, views);
            } catch (DownstreamServiceException ex) {
                log.warn("Replacement search failed for {}: {}", location, ex.getMessage());
                errors.add(location + ": " + ex.getMessage());
                byLocation.put(location, List.of());
            }
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("byLocation", byLocation);
        body.put("replacements", all);
        if (all.isEmpty()) {
            body.put("status", "insufficient_inventory");
            body.put("message", "No matching replacement in warehouse, regional store, or van stock");
        } else {
            body.put("status", "replacements_available");
        }
        if (!errors.isEmpty()) {
            body.put("searchErrors", errors);
        }
        return body;
    }

    private ResourceDto resolveFaultyDevice(TaskInstanceDocument task) {
        String explicit = firstNonBlank(
                inputString(task.getInputData(), "inventoryDeviceId", "inventory_device_id", "resourceId"),
                inputString(processInput(task), "inventoryDeviceId", "inventory_device_id", "resourceId"));
        if (explicit != null) {
            try {
                ResourceDto resource = inventoryStubClient.getResource(explicit);
                if (resource != null) {
                    return resource;
                }
            } catch (DownstreamServiceException ex) {
                log.warn("Installed device {} could not be loaded: {}", explicit, ex.getMessage());
            }
        }
        String serial = firstNonBlank(
                inputString(task.getInputData(), "serialNumber", "serial_number"),
                inputString(processInput(task), "serialNumber", "serial_number"),
                installedSerialOnOrder(task));
        if (serial == null) {
            return null;
        }
        try {
            ResourceSearchResult found =
                    inventoryStubClient.searchInstalled(
                            ResourceSearchQuery.builder().serialNumber(serial).limit(5).build());
            if (found == null || found.resources() == null || found.resources().isEmpty()) {
                return null;
            }
            return found.resources().get(0);
        } catch (DownstreamServiceException ex) {
            log.warn("Installed search failed for serial {}: {}", serial, ex.getMessage());
            return null;
        }
    }

    private String installedSerialOnOrder(TaskInstanceDocument task) {
        for (TaskInstanceDocument sibling : tasksOnOrder(task)) {
            for (TaskDeviceDocument device : taskDeviceRepository.findByTaskInstanceId(sibling.getId())) {
                if ("Installed".equalsIgnoreCase(device.getResourceStatus())
                        && device.getSerialNumber() != null
                        && !device.getSerialNumber().isBlank()) {
                    return device.getSerialNumber();
                }
            }
        }
        return null;
    }

    private Map<String, Object> assignedReplacement(TaskInstanceDocument task) {
        String id = firstNonBlank(remembered(task, "replacementResourceId"), remembered(task, "reservedResourceId"), reservedOnTask(task));
        if (id == null) {
            return null;
        }
        try {
            return deviceView(inventoryStubClient.getResource(id));
        } catch (DownstreamServiceException ex) {
            log.warn("Assigned replacement {} could not be loaded: {}", id, ex.getMessage());
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("id", id);
            return view;
        }
    }

    private String markReplacementConsumed(
            TaskInstanceDocument task, String tenantId, String replacementId, String confirmedSerial) {
        if (replacementId == null || reservationRepository == null) {
            return "installed";
        }
        AssetReservationDocument line = reservationRepository.findByTaskIdOrderByCreatedAtDesc(task.getId()).stream()
                .filter(row -> replacementId.equals(row.getExternalResourceId()))
                .findFirst()
                .orElse(null);
        if (line == null && task.getOrderId() != null) {
            line = reservationRepository.findByWorkOrderIdOrderByCreatedAtDesc(task.getOrderId()).stream()
                    .filter(row -> replacementId.equals(row.getExternalResourceId()))
                    .findFirst()
                    .orElse(null);
        }
        if (line == null) {
            return "installed";
        }
        if (confirmedSerial != null) {
            line.setConfirmedSerialNumber(confirmedSerial);
        }
        line.setStatus("consumed");
        line.setCustodyStatus("installed");
        line.setSyncStatus("synced");
        line.setSyncError(null);
        line.setLastSyncAt(Instant.now());
        line.setUpdatedAt(Instant.now());
        reservationRepository.save(line);
        if (inventoryClient != null) {
            try {
                inventoryClient.consumeInstall(
                        new InventoryConsumeRequest(
                                task.getId(),
                                task.getOrderId(),
                                tenantId,
                                line.getExternalResourceId(),
                                line.getReservationNumber(),
                                firstNonBlank(confirmedSerial, line.getConfirmedSerialNumber(), line.getSerialNumber()),
                                line.getResourceType(),
                                line.getCollectionLocation()));
            } catch (RuntimeException ex) {
                log.warn("Consume of replacement {} failed: {}", replacementId, ex.getMessage());
                line.setSyncStatus("failed");
                line.setSyncError(ex.getMessage());
                reservationRepository.save(line);
                return "installed_sync_failed";
            }
        }
        return "consumed";
    }

    @SuppressWarnings("unchecked")
    private void appendConfirmation(TaskInstanceDocument task, Map<String, Object> confirmation) {
        Map<String, Object> output =
                task.getOutputData() != null ? new LinkedHashMap<>(task.getOutputData()) : new LinkedHashMap<>();
        Object existing = output.get(OUTPUT_KEY);
        Map<String, Object> flow =
                existing instanceof Map<?, ?> map ? new LinkedHashMap<>((Map<String, Object>) map) : new LinkedHashMap<>();
        Object prior = flow.get("confirmations");
        List<Object> history = new ArrayList<>();
        if (prior instanceof List<?> list) {
            history.addAll(list);
        }
        history.add(confirmation);
        flow.put("confirmations", history);
        output.put(OUTPUT_KEY, flow);
        task.setOutputData(output);
        task.setUpdatedAt(Instant.now());
        taskRepository.save(task);
    }

    @SuppressWarnings("unchecked")
    private static Object rememberedObject(TaskInstanceDocument task, String key) {
        if (task.getOutputData() == null) {
            return null;
        }
        Object existing = task.getOutputData().get(OUTPUT_KEY);
        if (!(existing instanceof Map<?, ?> map)) {
            return null;
        }
        return map.get(key);
    }

    private String reservedOnTask(TaskInstanceDocument task) {
        List<TaskDeviceDocument> devices = taskDeviceRepository.findByTaskInstanceId(task.getId());
        if (devices == null || devices.isEmpty()) {
            return null;
        }
        return devices.stream()
                .filter(d -> "Reserved".equalsIgnoreCase(d.getResourceStatus()))
                .map(TaskDeviceDocument::getInventoryDeviceId)
                .findFirst()
                .orElse(null);
    }

    private void alignLocalSnapshots(
            TaskInstanceDocument task, ResourceDto replaced, ResourceDto replacement) {
        for (TaskInstanceDocument sibling : tasksOnOrder(task)) {
            if (replaced != null && replaced.id() != null) {
                taskDeviceRepository
                        .findByTaskInstanceIdAndInventoryDeviceId(sibling.getId(), replaced.id())
                        .ifPresent(doc -> {
                            doc.setResourceStatus(
                                    replaced.resourceStatus() != null ? replaced.resourceStatus() : "Suspended");
                            taskDeviceRepository.save(doc);
                        });
            }
            if (replacement != null && replacement.id() != null) {
                taskDeviceRepository
                        .findByTaskInstanceIdAndInventoryDeviceId(sibling.getId(), replacement.id())
                        .ifPresent(doc -> {
                            doc.setResourceStatus(
                                    replacement.resourceStatus() != null
                                            ? replacement.resourceStatus()
                                            : "Installed");
                            taskDeviceRepository.save(doc);
                        });
            }
        }
    }

    private void recordLocalFaultyReturn(
            TaskInstanceDocument task, String tenantId, ResourceDto updated, Map<String, Object> request) {
        if (assetCustodyService == null) {
            return;
        }
        String serial = updated != null && updated.serialNumber() != null
                ? updated.serialNumber()
                : str(request, "serialNumber", "serial_number");
        if (serial == null) {
            return;
        }
        try {
            assetCustodyService.recordFaultyReturn(
                    task.getId(),
                    tenantId,
                    serial,
                    updated != null ? updated.partNumber() : null,
                    str(request, "location"),
                    str(request, "notes"),
                    str(request, "performedBy", "actor"));
        } catch (RuntimeException ex) {
            log.warn("Local faulty-return record skipped for task {}: {}", task.getId(), ex.getMessage());
        }
    }

    private List<TaskInstanceDocument> tasksOnOrder(TaskInstanceDocument task) {
        if (task.getOrderId() == null || task.getOrderId().isBlank()) {
            return List.of(task);
        }
        List<TaskInstanceDocument> siblings =
                taskRepository.findByOrderIdAndTenantId(task.getOrderId(), task.getTenantId());
        return siblings.isEmpty() ? List.of(task) : siblings;
    }

    private Map<String, Object> processInput(TaskInstanceDocument task) {
        if (task.getProcessInstanceId() == null) {
            return Map.of();
        }
        return processRepository
                .findById(task.getProcessInstanceId())
                .map(ProcessInstanceDocument::getInputData)
                .orElse(Map.of());
    }

    private TaskInstanceDocument findTask(String taskId, String tenantId) {
        return taskRepository
                .findById(taskId)
                .filter(t -> tenantId.equals(t.getTenantId()))
                .orElseThrow(() -> new ResourceNotFoundException("Task instance not found"));
    }

    private Map<String, Object> ok(TaskInstanceDocument task, String status) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ok", true);
        body.put("status", status);
        body.put("taskId", task.getId());
        body.put("workOrderId", task.getOrderId());
        return body;
    }

    private Map<String, Object> failure(TaskInstanceDocument task, String code, String message) {
        Map<String, Object> body = ok(task, code);
        body.put("ok", false);
        body.put("code", code);
        body.put("message", message);
        remember(task, "lastError", message);
        return body;
    }

    @SuppressWarnings("unchecked")
    private void remember(TaskInstanceDocument task, String key, Object value) {
        Map<String, Object> output =
                task.getOutputData() != null ? new LinkedHashMap<>(task.getOutputData()) : new LinkedHashMap<>();
        Object existing = output.get(OUTPUT_KEY);
        Map<String, Object> flow =
                existing instanceof Map<?, ?> map ? new LinkedHashMap<>((Map<String, Object>) map) : new LinkedHashMap<>();
        flow.put(key, value);
        output.put(OUTPUT_KEY, flow);
        task.setOutputData(output);
        task.setUpdatedAt(Instant.now());
        taskRepository.save(task);
    }

    @SuppressWarnings("unchecked")
    private static String remembered(TaskInstanceDocument task, String key) {
        if (task.getOutputData() == null) {
            return null;
        }
        Object existing = task.getOutputData().get(OUTPUT_KEY);
        if (!(existing instanceof Map<?, ?> map)) {
            return null;
        }
        Object value = map.get(key);
        return value != null && !String.valueOf(value).isBlank() ? String.valueOf(value) : null;
    }

    private static Map<String, Object> deviceView(ResourceDto resource) {
        if (resource == null) {
            return Map.of();
        }
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("id", resource.id());
        view.put("partNumber", resource.partNumber());
        view.put("serialNumber", resource.serialNumber());
        view.put("resourceStatus", resource.resourceStatus());
        view.put("lifecycleState", resource.lifecycleState());
        view.put("stockLocation", stockLocation(resource));
        if (resource.fault() != null) {
            view.put("fault", resource.fault());
        }
        if (resource.replacement() != null) {
            view.put("replacement", resource.replacement());
        }
        if (resource.disposition() != null) {
            view.put("disposition", resource.disposition());
        }
        return view;
    }

    private static String stockLocation(ResourceDto resource) {
        if (resource.resourceCharacteristic() == null) {
            return null;
        }
        return resource.resourceCharacteristic().stream()
                .filter(c -> c != null && "stockLocation".equals(c.name()))
                .map(ResourceCharacteristicDto::value)
                .findFirst()
                .orElse(null);
    }

    private static boolean isFaulty(ResourceDto resource) {
        if (resource.fault() == null) {
            return false;
        }
        Object status = resource.fault().get("status");
        return status != null && "FAULTY".equalsIgnoreCase(String.valueOf(status));
    }

    private static TaskDeviceDto toDeviceDto(ResourceDto resource) {
        return new TaskDeviceDto(
                resource.id(),
                resource.name(),
                resource.partNumber(),
                resource.serialNumber(),
                resource.manufacturer(),
                resource.modelNumber(),
                resource.category(),
                resource.equipmentType(),
                resource.resourceStatus(),
                resource.type(),
                null,
                null,
                null,
                null,
                null);
    }

    private static String codeFor(DownstreamServiceException ex) {
        if (ex.getStatusCode() == 404) {
            return "not_found";
        }
        if (ex.getStatusCode() == 409) {
            return "conflict";
        }
        if (ex.getStatusCode() >= 500) {
            return "inventory_unavailable";
        }
        return "inventory_error";
    }

    private static String inputString(Map<String, Object> data, String... keys) {
        return str(data, keys);
    }

    private static String str(Map<String, Object> body, String... keys) {
        if (body == null) {
            return null;
        }
        for (String key : keys) {
            Object value = body.get(key);
            if (value != null && !String.valueOf(value).isBlank()) {
                return String.valueOf(value).trim();
            }
        }
        return null;
    }

    private static String firstNonBlank(String... values) {
        if (values == null) {
            return null;
        }
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }
}
