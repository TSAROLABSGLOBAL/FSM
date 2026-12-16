package com.wfm.integrated.process.service;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.common.exception.DownstreamServiceException;
import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.integration.inventory.InventoryStubClient;
import com.wfm.integrated.integration.inventory.dto.ResourceDto;
import com.wfm.integrated.process.domain.TaskFaultyDeviceDocument;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.repository.TaskFaultyDeviceRepository;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.FaultyDeviceDto;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Marks an installed, assigned inventory device faulty on a task and clears that fault.
 *
 * <p>The inventory stub is the system of record: {@code POST /resource/{id}/reportFault} raises
 * the fault and {@code POST /resource/{id}/clearFault} restores the previous lifecycle state
 * (in-service devices return to ASSIGNED). WFM persists the selection so the Task Details pane
 * survives a reload.
 */
@Service
public class FaultyDeviceService {

    static final int NOTES_MAX = 1024;
    static final String OTHER = "Other";
    static final String FAULTY_STATUS = "Faulty";

    private static final Map<String, String> FAULT_CODES = Map.of(
            "No Power", "NO_POWER",
            "No Signal", "NO_SIGNAL",
            "Hardware Failure", "HARDWARE_FAILURE",
            "Configuration Issue", "CONFIGURATION_ISSUE",
            OTHER, "OTHER");

    private final TaskInstanceRepository taskRepository;
    private final TaskFaultyDeviceRepository faultyDeviceRepository;
    private final InventoryStubClient inventoryStubClient;

    public FaultyDeviceService(
            TaskInstanceRepository taskRepository,
            TaskFaultyDeviceRepository faultyDeviceRepository,
            InventoryStubClient inventoryStubClient) {
        this.taskRepository = taskRepository;
        this.faultyDeviceRepository = faultyDeviceRepository;
        this.inventoryStubClient = inventoryStubClient;
    }

    public List<FaultyDeviceDto> list(String taskId, String tenantId) {
        TaskInstanceDocument task = findTask(taskId, tenantId);
        return faultyDeviceRepository.findByTaskInstanceIdOrderByCreatedAtAsc(task.getId()).stream()
                .map(FaultyDeviceService::toDto)
                .toList();
    }

    @Transactional
    public FaultyDeviceDto mark(String taskId, String tenantId, String reportedBy, FaultyDeviceDto request) {
        TaskInstanceDocument task = findTask(taskId, tenantId);
        String deviceId = requireDeviceId(request);
        String reason = requireReason(request != null ? request.faultReason() : null);
        String notes = normalizeNotes(reason, request != null ? request.notes() : null);
        if (faultyDeviceRepository
                .findByTaskInstanceIdAndInventoryDeviceId(task.getId(), deviceId)
                .isPresent()) {
            throw new BusinessRuleViolationException(
                    "Device " + deviceId + " is already marked faulty on this task");
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("faultCode", FAULT_CODES.get(reason));
        body.put("faultReason", reason);
        body.put("description", reason);
        body.put("severity", "MAJOR");
        body.put("taskId", task.getId());
        if (task.getOrderId() != null && !task.getOrderId().isBlank()) {
            body.put("workOrderId", task.getOrderId());
        }
        if (notes != null) {
            body.put("notes", notes);
        }
        if (reportedBy != null && !reportedBy.isBlank()) {
            body.put("reportedBy", reportedBy);
        }
        ResourceDto updated = reportFault(deviceId, body, reportedBy);

        TaskFaultyDeviceDocument doc = new TaskFaultyDeviceDocument();
        doc.setId(IdGenerator.newId());
        doc.setTaskInstanceId(task.getId());
        doc.setInventoryDeviceId(deviceId);
        doc.setName(firstNonBlank(updated != null ? updated.name() : null, request.name(), deviceId));
        doc.setPartNumber(firstNonBlank(updated != null ? updated.partNumber() : null, request.partNumber()));
        doc.setSerialNumber(firstNonBlank(updated != null ? updated.serialNumber() : null, request.serialNumber()));
        doc.setMacId(firstNonBlank(updated != null ? updated.macId() : null, request.macId()));
        doc.setAssetTag(firstNonBlank(updated != null ? updated.assetTag() : null, request.assetTag()));
        doc.setModelNumber(firstNonBlank(updated != null ? updated.modelNumber() : null, request.modelNumber()));
        doc.setManufacturer(firstNonBlank(updated != null ? updated.manufacturer() : null, request.manufacturer()));
        doc.setCategory(firstNonBlank(updated != null ? updated.category() : null, request.category()));
        doc.setEquipmentType(firstNonBlank(updated != null ? updated.equipmentType() : null, request.equipmentType()));
        // Inventory keeps in-service devices at resourceStatus=Installed so they stay on
        // GET /resource/installed. The task snapshot shown in faulty-device details is Faulty.
        doc.setResourceStatus(FAULTY_STATUS);
        doc.setLifecycleSubState(firstNonBlank(
                updated != null ? updated.lifecycleSubState() : null, request.lifecycleSubState(), "ASSIGNED"));
        doc.setDeviceType(firstNonBlank(updated != null ? updated.type() : null, request.type()));
        doc.setFaultReason(reason);
        doc.setNotes(notes);
        doc.setCreatedAt(Instant.now());
        return toDto(faultyDeviceRepository.save(doc));
    }

    /**
     * Reports the fault, replacing an open fault the stub already holds (for example a seeded
     * NMS alarm) with the reason chosen on the task. The stub rejects a second
     * {@code reportFault} until the open fault is cleared.
     */
    private ResourceDto reportFault(String deviceId, Map<String, Object> body, String reportedBy) {
        try {
            return inventoryStubClient.reportFault(deviceId, body);
        } catch (DownstreamServiceException ex) {
            if (!isOpenFaultConflict(ex)) {
                throw ex;
            }
        }
        Map<String, Object> clearBody = new LinkedHashMap<>();
        clearBody.put(
                "resolutionNotes",
                "Cleared the existing open fault so the task fault reason can be reported");
        if (reportedBy != null && !reportedBy.isBlank()) {
            clearBody.put("clearedBy", reportedBy);
        }
        inventoryStubClient.clearFault(deviceId, clearBody);
        return inventoryStubClient.reportFault(deviceId, body);
    }

    private static boolean isOpenFaultConflict(DownstreamServiceException ex) {
        String message = ex.getMessage();
        return ex.getStatusCode() == 409
                && message != null
                && message.toLowerCase(Locale.ROOT).contains("already has an open fault");
    }

    /**
     * Clears the open inventory fault and drops the local row. The stub restores the lifecycle
     * state captured before the fault, which returns an in-service device to ASSIGNED.
     *
     * @return the devices still marked faulty on the task, after this one has been removed
     */
    @Transactional
    public List<FaultyDeviceDto> clear(
            String taskId, String tenantId, String inventoryDeviceId, String clearedBy) {
        TaskInstanceDocument task = findTask(taskId, tenantId);
        TaskFaultyDeviceDocument doc = faultyDeviceRepository
                .findByTaskInstanceIdAndInventoryDeviceId(task.getId(), inventoryDeviceId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Device " + inventoryDeviceId + " is not marked faulty on this task"));

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("resolutionNotes", "Fault cleared from task " + task.getId());
        if (clearedBy != null && !clearedBy.isBlank()) {
            body.put("clearedBy", clearedBy);
        }
        try {
            inventoryStubClient.clearFault(inventoryDeviceId, body);
        } catch (DownstreamServiceException ex) {
            // 409: no open fault. 404: the resource is gone. Either way the device is not faulty,
            // so drop the task row instead of leaving it stuck in the pane.
            if (ex.getStatusCode() != 404 && ex.getStatusCode() != 409) {
                throw ex;
            }
        }
        faultyDeviceRepository.delete(doc);
        faultyDeviceRepository.flush();
        return faultyDeviceRepository.findByTaskInstanceIdOrderByCreatedAtAsc(task.getId()).stream()
                .map(FaultyDeviceService::toDto)
                .toList();
    }

    private TaskInstanceDocument findTask(String id, String tenantId) {
        return taskRepository
                .findById(id)
                .filter(t -> tenantId.equals(t.getTenantId()))
                .orElseThrow(() -> new ResourceNotFoundException("Task instance not found"));
    }

    private static String requireDeviceId(FaultyDeviceDto request) {
        if (request == null || request.inventoryDeviceId() == null || request.inventoryDeviceId().isBlank()) {
            throw new BusinessRuleViolationException("Inventory device id is required");
        }
        return request.inventoryDeviceId().trim();
    }

    private static String requireReason(String reason) {
        if (reason == null || reason.isBlank()) {
            throw new BusinessRuleViolationException("Fault reason is required");
        }
        String trimmed = reason.trim();
        if (!FAULT_CODES.containsKey(trimmed)) {
            throw new BusinessRuleViolationException("Unknown fault reason: " + trimmed);
        }
        return trimmed;
    }

    private static String normalizeNotes(String reason, String notes) {
        String trimmed = notes == null ? "" : notes.trim();
        if (trimmed.length() > NOTES_MAX) {
            throw new BusinessRuleViolationException(
                    "Notes must be " + NOTES_MAX + " characters or fewer");
        }
        if (OTHER.equals(reason) && trimmed.isEmpty()) {
            throw new BusinessRuleViolationException("Notes are required when fault reason is Other");
        }
        return trimmed.isEmpty() ? null : trimmed;
    }

    /** Older rows copied the inventory status Installed; details always present those as Faulty. */
    private static String displayStatus(String status) {
        if (status == null || status.isBlank() || "Installed".equalsIgnoreCase(status)) {
            return FAULTY_STATUS;
        }
        return status;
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

    private static FaultyDeviceDto toDto(TaskFaultyDeviceDocument doc) {
        return new FaultyDeviceDto(
                doc.getInventoryDeviceId(),
                doc.getName(),
                doc.getPartNumber(),
                doc.getSerialNumber(),
                doc.getMacId(),
                doc.getAssetTag(),
                doc.getModelNumber(),
                doc.getManufacturer(),
                doc.getCategory(),
                doc.getEquipmentType(),
                displayStatus(doc.getResourceStatus()),
                doc.getLifecycleSubState(),
                doc.getDeviceType(),
                doc.getFaultReason(),
                doc.getNotes(),
                doc.getCreatedAt());
    }
}
