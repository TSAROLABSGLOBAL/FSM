package com.wfm.integrated.integration.planning;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.config.PlanningIntegrationProperties;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.phase.OperationalPhase;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import com.wfm.integrated.territory.ResolvedTerritory;
import com.wfm.integrated.territory.TerritoryEnrichmentService;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Coordinates planning notify on task create and inbound plan-ready callbacks that advance
 * {@code operational_phase} out of {@code planning_pending}.
 */
@Service
public class PlanningCoordinationService {

    private static final Logger log = LoggerFactory.getLogger(PlanningCoordinationService.class);

    static final String PLANNING_OUTPUT_KEY = "planning";

    private final PlanningIntegrationProperties properties;
    private final PlanningSystem planningSystem;
    private final TaskInstanceRepository taskRepository;
    private final TerritoryEnrichmentService territoryEnrichmentService;

    public PlanningCoordinationService(
            PlanningIntegrationProperties properties,
            PlanningSystem planningSystem,
            TaskInstanceRepository taskRepository,
            TerritoryEnrichmentService territoryEnrichmentService) {
        this.properties = properties;
        this.planningSystem = planningSystem;
        this.taskRepository = taskRepository;
        this.territoryEnrichmentService = territoryEnrichmentService;
    }

    /**
     * After a task is persisted: if the activity type requires planning and provider is not noop,
     * keep/set {@code planning_pending} and notify the configured planner.
     */
    public void onTaskCreated(TaskInstanceDocument task) {
        if (task == null) {
            return;
        }
        String activityType = resolveActivityType(task);
        if (!properties.isPlanningActivityType(activityType)) {
            log.debug(
                    "Planning not required for task {} activityType={}",
                    task.getId(),
                    activityType);
            return;
        }

        task.setOperationalPhase(OperationalPhase.PLANNING_PENDING.wireValue());
        task.setUpdatedAt(Instant.now());
        TaskInstanceDocument saved = taskRepository.save(task);

        if (properties.isNoOp()) {
            log.debug(
                    "Planning provider noop — task {} in planning_pending without external notify",
                    saved.getId());
            return;
        }

        PlanningRequest request = toRequest(saved, activityType);
        try {
            planningSystem.notifyPlanningRequired(request);
            log.info(
                    "Planning required for task {} (activityType={}, provider={})",
                    saved.getId(),
                    activityType,
                    properties.normalizeProvider());
        } catch (RuntimeException ex) {
            // Keep planning_pending so the closed loop still works if the mail/gateway is down
            log.error(
                    "Planning notify failed for task {} — leaving planning_pending (provider={}): {}",
                    saved.getId(),
                    properties.normalizeProvider(),
                    ex.getMessage());
        }
    }

    /**
     * Advances the task out of {@code planning_pending} when a plan/BoM is ready (or rejected).
     * Approved → {@code asset_reservation_pending}; rejected → {@code exception}.
     */
    @Transactional
    public TaskInstanceDocument onPlanReady(PlanReadyEvent event) {
        if (event == null || (blank(event.taskId()) && blank(event.workOrderId()))) {
            throw new BusinessRuleViolationException(
                    "plan-ready requires taskId and/or workOrderId");
        }

        TaskInstanceDocument task = resolveTask(event);
        String approval =
                event.approvalStatus() == null
                        ? "approved"
                        : event.approvalStatus().trim().toLowerCase(Locale.ROOT);

        Map<String, Object> output =
                task.getOutputData() != null
                        ? new HashMap<>(task.getOutputData())
                        : new HashMap<>();
        // Merge so attached document refs survive plan-ready; app shows them only when approved.
        @SuppressWarnings("unchecked")
        Map<String, Object> planning =
                output.get(PLANNING_OUTPUT_KEY) instanceof Map<?, ?> existing
                        ? new LinkedHashMap<>((Map<String, Object>) existing)
                        : new LinkedHashMap<>();
        planning.put("planRef", event.planRef());
        planning.put("bomRef", event.bomRef());
        planning.put("planVersion", event.planVersion());
        planning.put("approvalStatus", approval);
        planning.put("receivedAt", Instant.now().toString());
        if (event.metadata() != null && !event.metadata().isEmpty()) {
            planning.put("metadata", event.metadata());
        }
        output.put(PLANNING_OUTPUT_KEY, planning);
        task.setOutputData(output);

        if ("rejected".equals(approval) || "failed".equals(approval)) {
            task.setOperationalPhase(OperationalPhase.EXCEPTION.wireValue());
            task.setErrorMessage(
                    "Planning rejected"
                            + (event.planRef() != null ? " (planRef=" + event.planRef() + ")" : ""));
        } else {
            task.setOperationalPhase(OperationalPhase.ASSET_RESERVATION_PENDING.wireValue());
            task.setErrorMessage(null);
        }
        task.setUpdatedAt(Instant.now());
        TaskInstanceDocument saved = taskRepository.save(task);
        log.info(
                "Plan ready for task {} → phase={} approval={}",
                saved.getId(),
                saved.getOperationalPhase(),
                approval);
        return saved;
    }

    private TaskInstanceDocument resolveTask(PlanReadyEvent event) {
        String tenantId = blank(event.tenantId()) ? "default" : event.tenantId();
        if (!blank(event.taskId())) {
            return taskRepository
                    .findById(event.taskId())
                    .filter(t -> tenantId.equals(t.getTenantId()) || t.getTenantId() == null)
                    .orElseThrow(
                            () ->
                                    new ResourceNotFoundException(
                                            "Task not found: " + event.taskId()));
        }
        List<TaskInstanceDocument> byOrder =
                taskRepository.findByOrderIdAndTenantId(event.workOrderId(), tenantId);
        TaskInstanceDocument waiting =
                byOrder.stream()
                        .filter(
                                t ->
                                        OperationalPhase.PLANNING_PENDING
                                                .wireValue()
                                                .equals(t.getOperationalPhase()))
                        .findFirst()
                        .orElse(byOrder.isEmpty() ? null : byOrder.get(0));
        if (waiting == null) {
            throw new ResourceNotFoundException(
                    "No task found for workOrderId=" + event.workOrderId());
        }
        return waiting;
    }

    private PlanningRequest toRequest(TaskInstanceDocument task, String activityType) {
        Map<String, Object> location =
                task.getLocation() != null ? task.getLocation() : Map.of();
        String address = null;
        if (location.get("address") != null) {
            address = String.valueOf(location.get("address"));
        }
        Instant target = task.getScheduledEnd();
        ResolvedTerritory territory =
                territoryEnrichmentService.resolveForTask(task).orElse(null);
        Map<String, Object> territoryMap =
                territory != null ? territory.toMap() : Map.of();
        String regionCode = territory != null ? territory.regionCode() : null;
        String stateCode = territory != null ? territory.stateCode() : null;
        String branchCode = territory != null ? territory.branchCode() : null;
        List<String> recipients =
                properties.resolveNotifyEmailRecipients(regionCode, stateCode, branchCode);
        return new PlanningRequest(
                task.getOrderId(),
                task.getId(),
                task.getTenantId(),
                activityType,
                task.getPriority(),
                target,
                address,
                location,
                List.of(),
                task.getId(),
                recipients,
                territoryMap,
                regionCode);
    }

    public static String resolveActivityType(TaskInstanceDocument task) {
        if (task.getTaskType() != null && !task.getTaskType().isBlank()) {
            // Prefer explicit activity_type in input when present
            if (task.getInputData() != null) {
                Object activity = firstNonBlank(
                        task.getInputData().get("activity_type"),
                        task.getInputData().get("activityType"));
                if (activity != null) {
                    return String.valueOf(activity);
                }
            }
            return task.getTaskType();
        }
        if (task.getInputData() != null) {
            Object activity = firstNonBlank(
                    task.getInputData().get("activity_type"),
                    task.getInputData().get("activityType"));
            if (activity != null) {
                return String.valueOf(activity);
            }
        }
        return null;
    }

    private static Object firstNonBlank(Object a, Object b) {
        if (a != null && !String.valueOf(a).isBlank()) {
            return a;
        }
        if (b != null && !String.valueOf(b).isBlank()) {
            return b;
        }
        return null;
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
