package com.wfm.integrated.inventory;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.config.InventoryIntegrationProperties;
import com.wfm.integrated.integration.crm.CrmStatusSyncService;
import com.wfm.integrated.inventory.domain.AssetReservationDocument;
import com.wfm.integrated.inventory.repository.AssetReservationRepository;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.phase.OperationalPhase;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AssetReservationService {

    private static final Logger log = LoggerFactory.getLogger(AssetReservationService.class);

    private final InventoryClient inventoryClient;
    private final InventoryIntegrationProperties properties;
    private final AssetReservationRepository reservationRepository;
    private final TaskInstanceRepository taskRepository;
    private final CrmStatusSyncService crmStatusSyncService;

    public AssetReservationService(
            InventoryClient inventoryClient,
            InventoryIntegrationProperties properties,
            AssetReservationRepository reservationRepository,
            TaskInstanceRepository taskRepository,
            @Lazy @Autowired(required = false) CrmStatusSyncService crmStatusSyncService) {
        this.inventoryClient = inventoryClient;
        this.properties = properties;
        this.reservationRepository = reservationRepository;
        this.taskRepository = taskRepository;
        this.crmStatusSyncService = crmStatusSyncService;
    }

    public Map<String, Object> providerInfo() {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("provider", properties.normalizeProvider());
        info.put("enabled", properties.isEnabled());
        return info;
    }

    public List<InventoryResource> search(InventorySearchQuery query) {
        requireEnabled();
        return inventoryClient.search(query);
    }

    @Transactional
    public Map<String, Object> reserve(
            String taskId,
            String tenantId,
            String externalResourceId,
            String resourceType,
            String partNumber,
            String serialNumber,
            String collectionLocation,
            Integer quantity) {
        requireEnabled();
        TaskInstanceDocument task = findTask(taskId, tenantId);
        task.setOperationalPhase(OperationalPhase.ASSET_RESERVATION_PENDING.wireValue());
        task.setUpdatedAt(Instant.now());
        taskRepository.save(task);

        InventoryReserveRequest request =
                new InventoryReserveRequest(
                        task.getId(),
                        task.getOrderId(),
                        tenantId,
                        externalResourceId,
                        resourceType,
                        partNumber,
                        serialNumber,
                        collectionLocation,
                        quantity != null && quantity > 0 ? quantity : 1);

        InventoryReservationResult result = inventoryClient.reserve(request);

        AssetReservationDocument row = new AssetReservationDocument();
        row.setId(IdGenerator.newId());
        row.setTenantId(tenantId != null ? tenantId : "default");
        row.setTaskId(task.getId());
        row.setWorkOrderId(task.getOrderId());
        row.setExternalResourceId(result.externalResourceId());
        row.setResourceType(resourceType);
        row.setPartNumber(partNumber);
        row.setSerialNumber(serialNumber);
        row.setCollectionLocation(result.collectionLocation());
        row.setQuantity(request.quantity());
        row.setStatus(result.status() != null ? result.status() : "reserved");
        row.setReservationNumber(result.reservationNumber());
        row.setProvider(properties.normalizeProvider());
        row.setCreatedAt(Instant.now());
        row.setUpdatedAt(Instant.now());
        reservationRepository.save(row);

        task.setOperationalPhase(OperationalPhase.ASSETS_RESERVED.wireValue());
        task.setUpdatedAt(Instant.now());
        taskRepository.save(task);

        if (crmStatusSyncService != null && task.getOrderId() != null) {
            crmStatusSyncService.onOperationalMilestone(
                    task.getOrderId(), OperationalPhase.ASSETS_RESERVED.wireValue(), null);
        }

        log.info(
                "Reserved asset {} for task {} reservation={}",
                result.externalResourceId(),
                taskId,
                result.reservationNumber());

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("reservation", toMap(row));
        body.put("operational_phase", task.getOperationalPhase());
        return body;
    }

    public List<Map<String, Object>> listAssets(String taskId) {
        TaskInstanceDocument task =
                taskRepository.findById(taskId).orElse(null);
        List<AssetReservationDocument> lines;
        if (task != null && task.getOrderId() != null && !task.getOrderId().isBlank()) {
            lines = reservationRepository.findByWorkOrderIdOrderByCreatedAtDesc(task.getOrderId());
        } else {
            lines = reservationRepository.findByTaskIdOrderByCreatedAtDesc(taskId);
        }
        return lines.stream().map(AssetReservationService::toMap).toList();
    }

    @Transactional
    public Map<String, Object> unreserve(String taskId, String tenantId, String reservationId) {
        requireEnabled();
        TaskInstanceDocument task = findTask(taskId, tenantId);
        AssetReservationDocument row =
                reservationRepository
                        .findById(reservationId)
                        .filter(
                                r ->
                                        taskId.equals(r.getTaskId())
                                                || (task.getOrderId() != null
                                                        && task.getOrderId()
                                                                .equals(r.getWorkOrderId())))
                        .orElseThrow(() -> new ResourceNotFoundException("Reservation not found"));
        inventoryClient.unreserve(row.getReservationNumber(), row.getExternalResourceId());
        row.setStatus("released");
        row.setUpdatedAt(Instant.now());
        reservationRepository.save(row);

        boolean stillReserved =
                reservationRepository.findByTaskIdAndStatus(row.getTaskId(), "reserved").stream()
                        .anyMatch(r -> !r.getId().equals(reservationId));
        if (!stillReserved) {
            task.setOperationalPhase(OperationalPhase.ASSET_RESERVATION_PENDING.wireValue());
            task.setUpdatedAt(Instant.now());
            taskRepository.save(task);
        }
        return Map.of("status", "released", "reservation_id", reservationId);
    }

    private void requireEnabled() {
        if (!properties.isEnabled()) {
            throw new BusinessRuleViolationException(
                    "Inventory provider is noop; enable stub or uim to reserve assets");
        }
    }

    private TaskInstanceDocument findTask(String taskId, String tenantId) {
        String tenant = tenantId != null && !tenantId.isBlank() ? tenantId : "default";
        return taskRepository
                .findById(taskId)
                .filter(t -> tenant.equals(t.getTenantId()) || t.getTenantId() == null)
                .orElseThrow(() -> new ResourceNotFoundException("Task instance not found"));
    }

    private static Map<String, Object> toMap(AssetReservationDocument row) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", row.getId());
        m.put("task_id", row.getTaskId());
        m.put("work_order_id", row.getWorkOrderId());
        m.put("external_resource_id", row.getExternalResourceId());
        m.put("resource_type", row.getResourceType());
        m.put("part_number", row.getPartNumber());
        m.put("serial_number", row.getSerialNumber());
        m.put("collection_location", row.getCollectionLocation());
        m.put("quantity", row.getQuantity());
        m.put("status", row.getStatus());
        m.put("custody_status", row.getCustodyStatus());
        m.put("confirmed_serial_number", row.getConfirmedSerialNumber());
        m.put("reservation_number", row.getReservationNumber());
        m.put("provider", row.getProvider());
        m.put("sync_status", row.getSyncStatus());
        m.put("sync_error", row.getSyncError());
        m.put("last_sync_at", row.getLastSyncAt());
        m.put("created_at", row.getCreatedAt());
        return m;
    }
}
