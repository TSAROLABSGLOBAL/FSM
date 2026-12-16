package com.wfm.integrated.integration.planning;

import com.wfm.integrated.config.PlanningIntegrationProperties;
import com.wfm.integrated.integration.documents.PlanningDocumentService;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.phase.OperationalPhase;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import com.wfm.integrated.process.service.ProcessService;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.TaskInstanceResponse;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Closes the planning loop: approved SharePoint/planning doc or plan-ready callback completes the
 * design task and unlocks the next BPMN activity (e.g. BOM / asset reservation).
 */
@Service
public class PlanningWorkflowAdvanceService {

    private static final Logger log = LoggerFactory.getLogger(PlanningWorkflowAdvanceService.class);

    private final PlanningIntegrationProperties properties;
    private final PlanningCoordinationService planningCoordinationService;
    private final TaskInstanceRepository taskRepository;
    private final ProcessService processService;

    public PlanningWorkflowAdvanceService(
            PlanningIntegrationProperties properties,
            PlanningCoordinationService planningCoordinationService,
            TaskInstanceRepository taskRepository,
            @Lazy ProcessService processService) {
        this.properties = properties;
        this.planningCoordinationService = planningCoordinationService;
        this.taskRepository = taskRepository;
        this.processService = processService;
    }

    /**
     * After an {@code _approved} planning document is registered for a task in {@code planning_pending}.
     */
    @Transactional
    public TaskInstanceResponse advanceAfterApprovedDocument(
            String taskId, String tenantId, String filename, String externalRef) {
        if (!properties.autoAdvanceEnabled()) {
            log.debug("Planning auto-advance disabled; skipping task {}", taskId);
            return null;
        }
        TaskInstanceDocument task = findTask(taskId, tenantId);
        if (isTerminal(task)) {
            return null;
        }
        if (!properties.isPlanningActivityType(PlanningCoordinationService.resolveActivityType(task))) {
            return null;
        }
        if (!PlanningDocumentService.filenameEndsWithApproved(filename)) {
            return null;
        }

        markPlanReady(task, filename, externalRef, Map.of("source", "sharepoint-document"));
        TaskInstanceResponse completed =
                processService.completePlanningDesignTask(taskId, tenantId != null ? tenantId : task.getTenantId());
        log.info(
                "Planning workflow advanced for task {} after approved document {}",
                taskId,
                filename);
        return completed;
    }

    /** After {@link PlanningCoordinationService#onPlanReady(PlanReadyEvent)} when approval is granted. */
    @Transactional
    public TaskInstanceResponse advanceAfterPlanReady(TaskInstanceDocument task) {
        if (!properties.autoAdvanceEnabled() || task == null) {
            return null;
        }
        if (isTerminal(task)) {
            return null;
        }
        String approval = readApprovalStatus(task);
        if (!"approved".equals(approval)) {
            return null;
        }
        String tenant = task.getTenantId() != null ? task.getTenantId() : "default";
        TaskInstanceResponse completed = processService.completePlanningDesignTask(task.getId(), tenant);
        log.info("Planning workflow advanced for task {} after plan-ready callback", task.getId());
        return completed;
    }

    private void markPlanReady(
            TaskInstanceDocument task,
            String filename,
            String externalRef,
            Map<String, Object> metadata) {
        if (!OperationalPhase.PLANNING_PENDING.wireValue().equals(task.getOperationalPhase())) {
            return;
        }
        Map<String, Object> meta = new HashMap<>(metadata != null ? metadata : Map.of());
        meta.putIfAbsent("documentFilename", filename);
        if (externalRef != null) {
            meta.putIfAbsent("documentExternalRef", externalRef);
        }
        planningCoordinationService.onPlanReady(
                new PlanReadyEvent(
                        task.getOrderId(),
                        task.getId(),
                        task.getTenantId(),
                        planRefFromFilename(filename),
                        null,
                        versionFromFilename(filename),
                        "approved",
                        meta));
    }

    static String planRefFromFilename(String filename) {
        if (filename == null) {
            return null;
        }
        String base = filename;
        int slash = Math.max(base.lastIndexOf('/'), base.lastIndexOf('\\'));
        if (slash >= 0) {
            base = base.substring(slash + 1);
        }
        int dot = base.lastIndexOf('.');
        return dot > 0 ? base.substring(0, dot) : base;
    }

    static String versionFromFilename(String filename) {
        if (filename == null) {
            return null;
        }
        String stem = planRefFromFilename(filename);
        int v = stem != null ? stem.toLowerCase(Locale.ROOT).lastIndexOf("_v") : -1;
        if (v >= 0 && v + 2 < stem.length()) {
            String tail = stem.substring(v + 2);
            int end = tail.indexOf('_');
            return end > 0 ? tail.substring(0, end) : tail;
        }
        return "v1";
    }

    private static String readApprovalStatus(TaskInstanceDocument task) {
        if (task.getOutputData() == null) {
            return "approved";
        }
        Object planning = task.getOutputData().get(PlanningCoordinationService.PLANNING_OUTPUT_KEY);
        if (planning instanceof Map<?, ?> map) {
            Object status = map.get("approvalStatus");
            if (status != null) {
                return String.valueOf(status).trim().toLowerCase(Locale.ROOT);
            }
        }
        return "approved";
    }

    private static boolean isTerminal(TaskInstanceDocument task) {
        String status = task.getStatus() != null ? task.getStatus().trim().toLowerCase(Locale.ROOT) : "";
        return "completed".equals(status)
                || "cancelled".equals(status)
                || "closed".equals(status)
                || "failed".equals(status);
    }

    private TaskInstanceDocument findTask(String taskId, String tenantId) {
        String tenant = tenantId != null && !tenantId.isBlank() ? tenantId : "default";
        return taskRepository
                .findById(taskId)
                .filter(t -> tenant.equals(t.getTenantId()) || t.getTenantId() == null)
                .orElseThrow(() -> new com.wfm.integrated.common.exception.ResourceNotFoundException(
                        "Task not found: " + taskId));
    }
}
