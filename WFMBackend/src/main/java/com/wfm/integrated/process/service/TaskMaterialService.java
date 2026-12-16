package com.wfm.integrated.process.service;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.integration.inventory.MaterialInventoryClient;
import com.wfm.integrated.integration.inventory.dto.MaterialDtos.MaterialQuantity;
import com.wfm.integrated.integration.inventory.dto.MaterialDtos.MaterialReservationDto;
import com.wfm.integrated.integration.inventory.dto.MaterialDtos.MaterialReservationLineDto;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.domain.TaskMaterialDocument;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import com.wfm.integrated.process.repository.TaskMaterialRepository;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.MaterialQuantityDto;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.TaskMaterialDto;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reserves, unreserves, confirms and releases Material Inventory quantities for a task, using the
 * task id as the inventory reservation number.
 *
 * <p>The inventory stub is the system of record. Every change reads or returns the stub
 * reservation, and the {@code task_materials} snapshot is rewritten from that response. Reserve
 * creates the reservation on first use and otherwise raises the target quantities through
 * {@code updateReservation}; unreserve lowers them the same way. Confirm moves every reserved
 * quantity to consumed (CONFIRMED); release moves confirmed quantity back to reserved.
 */
@Service
public class TaskMaterialService {

    static final String RESERVED = "RESERVED";
    static final String CONFIRMED = "CONFIRMED";
    static final String PARTIALLY_CONFIRMED = "PARTIALLY_CONFIRMED";

    private final TaskInstanceRepository taskRepository;
    private final TaskMaterialRepository materialRepository;
    private final MaterialInventoryClient materialClient;

    public TaskMaterialService(
            TaskInstanceRepository taskRepository,
            TaskMaterialRepository materialRepository,
            MaterialInventoryClient materialClient) {
        this.taskRepository = taskRepository;
        this.materialRepository = materialRepository;
        this.materialClient = materialClient;
    }

    public List<TaskMaterialDto> list(String taskId, String tenantId) {
        TaskInstanceDocument task = findTask(taskId, tenantId);
        return toDtos(materialRepository.findByTaskInstanceIdOrderByMaterialIdAsc(task.getId()));
    }

    /** Adds the requested quantities to what the task already has reserved. */
    @Transactional
    public List<TaskMaterialDto> reserve(String taskId, String tenantId, List<MaterialQuantityDto> requested) {
        TaskInstanceDocument task = findMutableTask(taskId, tenantId);
        Map<String, Integer> quantities = normalize(requested);
        String reservationNumber = task.getId();

        Optional<MaterialReservationDto> existing = materialClient.getReservation(reservationNumber);
        MaterialReservationDto result;
        if (existing.isEmpty()) {
            result = materialClient.reserve(reservationNumber, toQuantities(quantities));
        } else {
            List<MaterialQuantity> targets = new ArrayList<>();
            quantities.forEach((materialId, quantity) -> targets.add(findLine(existing.get(), materialId)
                    .map(line -> new MaterialQuantity(line.materialId(), line.reservedQuantity() + quantity))
                    .orElse(new MaterialQuantity(materialId, quantity))));
            result = materialClient.updateReservation(reservationNumber, targets);
        }
        return sync(task, result);
    }

    /** Gives back part of the reserved quantity of each listed material. */
    @Transactional
    public List<TaskMaterialDto> unreserve(String taskId, String tenantId, List<MaterialQuantityDto> requested) {
        TaskInstanceDocument task = findMutableTask(taskId, tenantId);
        Map<String, Integer> quantities = normalize(requested);
        MaterialReservationDto reservation = requireReservation(task);

        List<MaterialQuantity> targets = new ArrayList<>();
        quantities.forEach((materialId, quantity) -> {
            MaterialReservationLineDto line = findLine(reservation, materialId)
                    .orElseThrow(() -> new BusinessRuleViolationException(
                            "Material " + materialId + " is not reserved on this task"));
            if (quantity > line.reservedQuantity()) {
                throw new BusinessRuleViolationException("Cannot unreserve " + quantity + " of "
                        + line.materialId() + "; only " + line.reservedQuantity() + " reserved");
            }
            targets.add(new MaterialQuantity(line.materialId(), line.reservedQuantity() - quantity));
        });
        return sync(task, materialClient.updateReservation(task.getId(), targets));
    }

    /** Unreserves every reserved quantity on the task. Confirmed quantity is left in place. */
    @Transactional
    public List<TaskMaterialDto> unreserveAll(String taskId, String tenantId) {
        TaskInstanceDocument task = findMutableTask(taskId, tenantId);
        MaterialReservationDto reservation = requireReservation(task);
        List<MaterialQuantity> targets = lines(reservation).stream()
                .filter(line -> line.reservedQuantity() > 0)
                .map(line -> new MaterialQuantity(line.materialId(), 0))
                .toList();
        if (targets.isEmpty()) {
            throw new BusinessRuleViolationException("No reserved materials to unreserve on this task");
        }
        return sync(task, materialClient.updateReservation(task.getId(), targets));
    }

    /** Confirms every reserved quantity, completing the reservation. */
    @Transactional
    public List<TaskMaterialDto> confirm(String taskId, String tenantId) {
        TaskInstanceDocument task = findMutableTask(taskId, tenantId);
        MaterialReservationDto reservation = requireReservation(task);
        List<MaterialQuantity> lines = lines(reservation).stream()
                .filter(line -> line.reservedQuantity() > 0)
                .map(line -> new MaterialQuantity(line.materialId(), line.reservedQuantity()))
                .toList();
        if (lines.isEmpty()) {
            throw new BusinessRuleViolationException("No reserved materials to confirm on this task");
        }
        return sync(task, materialClient.confirm(task.getId(), lines));
    }

    /** Rolls every confirmed quantity back to reserved. */
    @Transactional
    public List<TaskMaterialDto> release(String taskId, String tenantId) {
        TaskInstanceDocument task = findMutableTask(taskId, tenantId);
        MaterialReservationDto reservation = requireReservation(task);
        List<MaterialQuantity> lines = lines(reservation).stream()
                .filter(line -> line.consumedQuantity() > 0)
                .map(line -> new MaterialQuantity(line.materialId(), line.consumedQuantity()))
                .toList();
        if (lines.isEmpty()) {
            throw new BusinessRuleViolationException("No confirmed materials to release on this task");
        }
        return sync(task, materialClient.release(task.getId(), lines));
    }

    /** Rewrites the task's material rows from the inventory reservation. */
    private List<TaskMaterialDto> sync(TaskInstanceDocument task, MaterialReservationDto reservation) {
        Map<String, TaskMaterialDocument> byMaterial = new LinkedHashMap<>();
        for (TaskMaterialDocument doc : materialRepository.findByTaskInstanceIdOrderByMaterialIdAsc(task.getId())) {
            byMaterial.put(key(doc.getMaterialId()), doc);
        }
        Instant now = Instant.now();
        Set<String> kept = new HashSet<>();
        for (MaterialReservationLineDto line : lines(reservation)) {
            if (line.reservedQuantity() == 0 && line.consumedQuantity() == 0) {
                continue;
            }
            TaskMaterialDocument doc = byMaterial.get(key(line.materialId()));
            if (doc == null) {
                doc = new TaskMaterialDocument();
                doc.setId(IdGenerator.newId());
                doc.setTaskInstanceId(task.getId());
                doc.setCreatedAt(now);
            }
            doc.setReservationNumber(reservation.reservationId() != null ? reservation.reservationId() : task.getId());
            doc.setMaterialId(line.materialId());
            doc.setMaterialName(line.materialName());
            doc.setPackSize(line.packSize());
            doc.setManufacturer(line.manufacturer());
            doc.setSpecifications(line.specifications());
            doc.setReservedQuantity(line.reservedQuantity());
            doc.setConfirmedQuantity(line.consumedQuantity());
            doc.setAvailableQuantity(line.availableQuantity());
            doc.setStatus(status(line.reservedQuantity(), line.consumedQuantity()));
            doc.setUpdatedAt(now);
            materialRepository.save(doc);
            kept.add(key(line.materialId()));
        }
        byMaterial.forEach((materialKey, doc) -> {
            if (!kept.contains(materialKey)) {
                materialRepository.delete(doc);
            }
        });
        materialRepository.flush();
        return toDtos(materialRepository.findByTaskInstanceIdOrderByMaterialIdAsc(task.getId()));
    }

    static String status(int reserved, int confirmed) {
        if (confirmed == 0) {
            return RESERVED;
        }
        return reserved == 0 ? CONFIRMED : PARTIALLY_CONFIRMED;
    }

    private MaterialReservationDto requireReservation(TaskInstanceDocument task) {
        return materialClient.getReservation(task.getId())
                .orElseThrow(() -> new ResourceNotFoundException("No materials are reserved on this task"));
    }

    private static Optional<MaterialReservationLineDto> findLine(MaterialReservationDto reservation, String materialId) {
        return lines(reservation).stream()
                .filter(line -> line.materialId() != null && line.materialId().equalsIgnoreCase(materialId))
                .findFirst();
    }

    private static List<MaterialReservationLineDto> lines(MaterialReservationDto reservation) {
        return reservation != null && reservation.materials() != null ? reservation.materials() : List.of();
    }

    private static Map<String, Integer> normalize(List<MaterialQuantityDto> requested) {
        if (requested == null || requested.isEmpty()) {
            throw new BusinessRuleViolationException("At least one material is required");
        }
        Map<String, Integer> quantities = new LinkedHashMap<>();
        Set<String> seen = new HashSet<>();
        for (MaterialQuantityDto item : requested) {
            if (item == null || item.materialId() == null || item.materialId().isBlank()) {
                throw new BusinessRuleViolationException("Material id is required");
            }
            if (item.quantity() <= 0) {
                throw new BusinessRuleViolationException("Quantity must be greater than zero");
            }
            String materialId = item.materialId().trim();
            if (!seen.add(key(materialId))) {
                throw new BusinessRuleViolationException("Material " + materialId + " is listed more than once");
            }
            quantities.put(materialId, item.quantity());
        }
        return quantities;
    }

    private static List<MaterialQuantity> toQuantities(Map<String, Integer> quantities) {
        return quantities.entrySet().stream()
                .map(entry -> new MaterialQuantity(entry.getKey(), entry.getValue()))
                .toList();
    }

    private static String key(String materialId) {
        return materialId == null ? "" : materialId.trim().toLowerCase(Locale.ROOT);
    }

    private TaskInstanceDocument findTask(String id, String tenantId) {
        return taskRepository
                .findById(id)
                .filter(t -> tenantId.equals(t.getTenantId()))
                .orElseThrow(() -> new ResourceNotFoundException("Task instance not found"));
    }

    private TaskInstanceDocument findMutableTask(String id, String tenantId) {
        TaskInstanceDocument task = findTask(id, tenantId);
        if ("completed".equalsIgnoreCase(task.getStatus())) {
            throw new BusinessRuleViolationException("Materials cannot be changed on a completed task");
        }
        return task;
    }

    private static List<TaskMaterialDto> toDtos(List<TaskMaterialDocument> docs) {
        return docs.stream().map(TaskMaterialService::toDto).toList();
    }

    private static TaskMaterialDto toDto(TaskMaterialDocument doc) {
        return new TaskMaterialDto(
                doc.getMaterialId(),
                doc.getMaterialName(),
                doc.getPackSize(),
                doc.getManufacturer(),
                doc.getSpecifications(),
                doc.getReservedQuantity(),
                doc.getConfirmedQuantity(),
                doc.getAvailableQuantity(),
                doc.getStatus(),
                doc.getReservationNumber(),
                doc.getCreatedAt(),
                doc.getUpdatedAt());
    }
}
