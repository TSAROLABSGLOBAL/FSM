package com.wfm.integrated.inventory;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.config.InventoryIntegrationProperties;
import com.wfm.integrated.inventory.domain.AssetReservationDocument;
import com.wfm.integrated.inventory.repository.AssetReservationRepository;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.phase.OperationalPhase;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * On task complete: consume/install used assets and return unused reservations to inventory.
 * Failures mark {@code inventory_sync_exception} and leave the task in {@code exception} for retry.
 */
@Service
public class AssetInventorySyncService {

    private static final Logger log = LoggerFactory.getLogger(AssetInventorySyncService.class);

    private static final Set<String> TERMINAL_SYNC =
            Set.of("consumed", "returned_synced", "faulty_returned_synced", "released", "unavailable");

    private final InventoryClient inventoryClient;
    private final InventoryIntegrationProperties properties;
    private final AssetReservationRepository reservationRepository;
    private final TaskInstanceRepository taskRepository;

    public AssetInventorySyncService(
            InventoryClient inventoryClient,
            InventoryIntegrationProperties properties,
            AssetReservationRepository reservationRepository,
            TaskInstanceRepository taskRepository) {
        this.inventoryClient = inventoryClient;
        this.properties = properties;
        this.reservationRepository = reservationRepository;
        this.taskRepository = taskRepository;
    }

    public boolean isEnabled() {
        return properties.isEnabled();
    }

    /**
     * Sync inventory for a task about to complete. Returns a summary map for output_data.
     * When provider is noop or there are no open lines, returns a skipped summary.
     *
     * @throws BusinessRuleViolationException when sync fails (task should stay incomplete)
     */
    @Transactional
    public Map<String, Object> syncOnTaskComplete(String taskId, String tenantId) {
        if (!properties.isEnabled()) {
            return Map.of("status", "skipped", "reason", "inventory_provider_noop");
        }

        TaskInstanceDocument task = findTask(taskId, tenantId);
        List<AssetReservationDocument> lines = linesForTaskScope(task);
        List<AssetReservationDocument> open =
                lines.stream().filter(this::needsSync).toList();
        if (open.isEmpty()) {
            return Map.of("status", "skipped", "reason", "no_open_reservations", "count", 0);
        }

        task.setOperationalPhase(OperationalPhase.INVENTORY_UPDATE_PENDING.wireValue());
        task.setUpdatedAt(Instant.now());
        taskRepository.save(task);

        List<Map<String, Object>> results = new ArrayList<>();
        List<String> errors = new ArrayList<>();

        for (AssetReservationDocument line : open) {
            try {
                if (shouldReturnFaulty(line)) {
                    inventoryClient.returnFaulty(
                            new InventoryFaultyReturnRequest(
                                    taskId,
                                    line.getWorkOrderId(),
                                    tenantId,
                                    line.getExternalResourceId(),
                                    line.getReservationNumber(),
                                    firstNonBlank(
                                            line.getConfirmedSerialNumber(), line.getSerialNumber()),
                                    line.getResourceType(),
                                    line.getCollectionLocation(),
                                    "faulty_returned"));
                    line.setStatus("faulty_returned_synced");
                    line.setSyncStatus("synced");
                    line.setSyncError(null);
                    results.add(lineResult(line, "faulty_returned"));
                } else if (shouldReturn(line)) {
                    inventoryClient.returnUnused(
                            line.getReservationNumber(), line.getExternalResourceId());
                    line.setStatus("returned_synced");
                    line.setSyncStatus("synced");
                    line.setSyncError(null);
                    results.add(lineResult(line, "returned"));
                } else {
                    inventoryClient.consumeInstall(
                            new InventoryConsumeRequest(
                                    taskId,
                                    line.getWorkOrderId(),
                                    tenantId,
                                    line.getExternalResourceId(),
                                    line.getReservationNumber(),
                                    firstNonBlank(
                                            line.getConfirmedSerialNumber(), line.getSerialNumber()),
                                    line.getResourceType(),
                                    line.getCollectionLocation()));
                    line.setStatus("consumed");
                    line.setCustodyStatus(
                            line.getCustodyStatus() == null ? "installed" : line.getCustodyStatus());
                    line.setSyncStatus("synced");
                    line.setSyncError(null);
                    results.add(lineResult(line, "consumed"));
                }
                line.setLastSyncAt(Instant.now());
                line.setUpdatedAt(Instant.now());
                reservationRepository.save(line);
            } catch (RuntimeException ex) {
                String msg = ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName();
                line.setSyncStatus("failed");
                line.setSyncError(msg);
                line.setLastSyncAt(Instant.now());
                line.setUpdatedAt(Instant.now());
                reservationRepository.save(line);
                errors.add(line.getId() + ": " + msg);
                results.add(lineResult(line, "failed"));
                log.error(
                        "Inventory sync failed for reservation {} task {}: {}",
                        line.getId(),
                        taskId,
                        msg);
            }
        }

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("status", errors.isEmpty() ? "synced" : "failed");
        summary.put("count", open.size());
        summary.put("results", results);
        if (!errors.isEmpty()) {
            summary.put("errors", errors);
            summary.put("exception_code", "inventory_sync_exception");
            task.setOperationalPhase(OperationalPhase.EXCEPTION.wireValue());
            task.setErrorMessage("Inventory sync failed: " + String.join("; ", errors));
            Map<String, Object> output =
                    task.getOutputData() != null
                            ? new HashMap<>(task.getOutputData())
                            : new HashMap<>();
            output.put("inventory_sync", summary);
            task.setOutputData(output);
            task.setUpdatedAt(Instant.now());
            taskRepository.save(task);
            throw new BusinessRuleViolationException(
                    "Inventory sync failed ("
                            + errors.size()
                            + " line(s)) — task held in exception for retry");
        }

        log.info("Inventory sync OK for task {} ({} lines)", taskId, open.size());
        return summary;
    }

    /** Retry failed sync lines for a task (manual or scheduled). */
    @Transactional
    public Map<String, Object> retrySync(String taskId, String tenantId) {
        if (!properties.isEnabled()) {
            throw new BusinessRuleViolationException("Inventory provider is noop");
        }
        TaskInstanceDocument task = findTask(taskId, tenantId);
        // Reset failed lines so needsSync picks them up
        for (AssetReservationDocument line :
                reservationRepository.findByTaskIdOrderByCreatedAtDesc(taskId)) {
            if ("failed".equalsIgnoreCase(nullToEmpty(line.getSyncStatus()))) {
                line.setSyncStatus(null);
                line.setSyncError(null);
                line.setUpdatedAt(Instant.now());
                reservationRepository.save(line);
            }
        }
        Map<String, Object> summary = syncOnTaskComplete(taskId, tenantId);
        // If sync succeeded after prior exception, clear error so dispatcher can complete again
        if ("synced".equals(summary.get("status")) || "skipped".equals(summary.get("status"))) {
            task = findTask(taskId, tenantId);
            if (OperationalPhase.EXCEPTION.wireValue().equals(task.getOperationalPhase())
                    && task.getErrorMessage() != null
                    && task.getErrorMessage().contains("Inventory sync")) {
                task.setOperationalPhase(OperationalPhase.INVENTORY_UPDATE_PENDING.wireValue());
                task.setErrorMessage(null);
                Map<String, Object> output =
                        task.getOutputData() != null
                                ? new HashMap<>(task.getOutputData())
                                : new HashMap<>();
                output.put("inventory_sync", summary);
                task.setOutputData(output);
                task.setUpdatedAt(Instant.now());
                taskRepository.save(task);
            }
        }
        return summary;
    }

    /** Scheduled sweep: retry reservations stuck in sync_status=failed. */
    @Transactional
    public int retryFailedReservations(int limit) {
        if (!properties.isEnabled()) {
            return 0;
        }
        List<AssetReservationDocument> failed =
                reservationRepository.findBySyncStatusOrderByUpdatedAtAsc("failed");
        int attempted = 0;
        for (AssetReservationDocument line : failed) {
            if (attempted >= limit) {
                break;
            }
            try {
                retrySync(line.getTaskId(), line.getTenantId());
                attempted++;
            } catch (RuntimeException ex) {
                log.warn(
                        "Scheduled inventory retry failed for task {}: {}",
                        line.getTaskId(),
                        ex.getMessage());
                attempted++;
            }
        }
        return attempted;
    }

    public List<Map<String, Object>> listRecentReservations(int limit) {
        int size = limit > 0 ? Math.min(limit, 200) : 50;
        return reservationRepository.findAllByOrderByCreatedAtDesc(PageRequest.of(0, size)).stream()
                .map(AssetInventorySyncService::toMap)
                .toList();
    }

    /** Cancel path: unreserve open lines that were never consumed. */
    @Transactional
    public int releaseOpenForTask(String taskId) {
        if (!properties.isEnabled()) {
            return 0;
        }
        int released = 0;
        for (AssetReservationDocument line :
                reservationRepository.findByTaskIdOrderByCreatedAtDesc(taskId)) {
            String status = nullToEmpty(line.getStatus()).toLowerCase(Locale.ROOT);
            if (TERMINAL_SYNC.contains(status) || "released".equals(status)) {
                continue;
            }
            try {
                inventoryClient.unreserve(line.getReservationNumber(), line.getExternalResourceId());
            } catch (RuntimeException ex) {
                log.warn(
                        "Unreserve on cancel failed for {}: {}",
                        line.getId(),
                        ex.getMessage());
            }
            line.setStatus("released");
            line.setSyncStatus("synced");
            line.setSyncError(null);
            line.setLastSyncAt(Instant.now());
            line.setUpdatedAt(Instant.now());
            reservationRepository.save(line);
            released++;
        }
        return released;
    }

    private boolean needsSync(AssetReservationDocument line) {
        String status = nullToEmpty(line.getStatus()).toLowerCase(Locale.ROOT);
        if (TERMINAL_SYNC.contains(status)) {
            return false;
        }
        if ("synced".equalsIgnoreCase(nullToEmpty(line.getSyncStatus()))) {
            return false;
        }
        return "reserved".equals(status)
                || "in_custody".equals(status)
                || "collected".equals(status)
                || "installed".equals(status)
                || "returned".equals(status)
                || "faulty_returned".equals(status)
                || "failed".equalsIgnoreCase(nullToEmpty(line.getSyncStatus()));
    }

    private static boolean shouldReturn(AssetReservationDocument line) {
        String status = nullToEmpty(line.getStatus()).toLowerCase(Locale.ROOT);
        String custody = nullToEmpty(line.getCustodyStatus()).toLowerCase(Locale.ROOT);
        return "returned".equals(status) || "returned".equals(custody);
    }

    private static boolean shouldReturnFaulty(AssetReservationDocument line) {
        String status = nullToEmpty(line.getStatus()).toLowerCase(Locale.ROOT);
        String custody = nullToEmpty(line.getCustodyStatus()).toLowerCase(Locale.ROOT);
        return "faulty_returned".equals(status) || "faulty_returned".equals(custody);
    }

    private static Map<String, Object> lineResult(AssetReservationDocument line, String action) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("reservation_id", line.getId());
        m.put("external_resource_id", line.getExternalResourceId());
        m.put("action", action);
        m.put("status", line.getStatus());
        m.put("sync_status", line.getSyncStatus());
        return m;
    }

    private static Map<String, Object> toMap(AssetReservationDocument row) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", row.getId());
        m.put("task_id", row.getTaskId());
        m.put("work_order_id", row.getWorkOrderId());
        m.put("external_resource_id", row.getExternalResourceId());
        m.put("part_number", row.getPartNumber());
        m.put("serial_number", row.getSerialNumber());
        m.put("status", row.getStatus());
        m.put("custody_status", row.getCustodyStatus());
        m.put("sync_status", row.getSyncStatus());
        m.put("sync_error", row.getSyncError());
        m.put("provider", row.getProvider());
        m.put("created_at", row.getCreatedAt());
        m.put("last_sync_at", row.getLastSyncAt());
        return m;
    }

    private TaskInstanceDocument findTask(String taskId, String tenantId) {
        String tenant = tenantId != null && !tenantId.isBlank() ? tenantId : "default";
        return taskRepository
                .findById(taskId)
                .filter(t -> tenant.equals(t.getTenantId()) || t.getTenantId() == null)
                .orElseThrow(() -> new ResourceNotFoundException("Task instance not found"));
    }

    private List<AssetReservationDocument> linesForTaskScope(TaskInstanceDocument task) {
        if (task.getOrderId() != null && !task.getOrderId().isBlank()) {
            return reservationRepository.findByWorkOrderIdOrderByCreatedAtDesc(task.getOrderId());
        }
        return reservationRepository.findByTaskIdOrderByCreatedAtDesc(task.getId());
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }

    private static String firstNonBlank(String a, String b) {
        if (a != null && !a.isBlank()) {
            return a;
        }
        if (b != null && !b.isBlank()) {
            return b;
        }
        return null;
    }
}
