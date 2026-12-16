package com.wfm.integrated.manualaudit;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.manualaudit.domain.ManualAuditDecisionDocument;
import com.wfm.integrated.manualaudit.repository.ManualAuditDecisionRepository;
import com.wfm.integrated.notification.service.NotificationService;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.phase.OperationalPhase;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ManualAuditService {

    private static final Logger log = LoggerFactory.getLogger(ManualAuditService.class);

    private final TaskInstanceRepository taskRepository;
    private final ManualAuditDecisionRepository decisionRepository;
    private final NotificationService notificationService;

    public ManualAuditService(
            TaskInstanceRepository taskRepository,
            ManualAuditDecisionRepository decisionRepository,
            NotificationService notificationService) {
        this.taskRepository = taskRepository;
        this.decisionRepository = decisionRepository;
        this.notificationService = notificationService;
    }

    public List<Map<String, Object>> listQueue(String tenantId) {
        String tenant = tenantOrDefault(tenantId);
        return taskRepository
                .findByTenantIdAndOperationalPhase(
                        tenant, OperationalPhase.MANUAL_AUDIT_PENDING.wireValue())
                .stream()
                .map(this::toQueueItem)
                .toList();
    }

    public Map<String, Object> getQueueItem(String taskId, String tenantId) {
        TaskInstanceDocument task = findTask(taskId, tenantId);
        if (!OperationalPhase.MANUAL_AUDIT_PENDING.wireValue().equals(task.getOperationalPhase())) {
            throw new BusinessRuleViolationException(
                    "Task is not in manual_audit_pending (phase=" + task.getOperationalPhase() + ")");
        }
        Map<String, Object> body = toQueueItem(task);
        body.put("decisions", listDecisions(taskId));
        return body;
    }

    public List<Map<String, Object>> listDecisions(String taskId) {
        return decisionRepository.findByTaskIdOrderByCreatedAtDesc(taskId).stream()
                .map(ManualAuditService::toDecisionMap)
                .toList();
    }

    @Transactional
    public Map<String, Object> decide(
            String taskId, String tenantId, String decisionRaw, String reason, String actor) {
        String decision = ManualAuditDecisionType.normalize(decisionRaw);
        if (!ManualAuditDecisionType.isKnown(decision)) {
            throw new BusinessRuleViolationException(
                    "Unknown decision '%s' (expected approved|rejected|retake_requested)"
                            .formatted(decisionRaw));
        }
        if (reason == null || reason.isBlank()) {
            throw new BusinessRuleViolationException("reason is required for manual audit decisions");
        }

        TaskInstanceDocument task = findTask(taskId, tenantId);
        if (!OperationalPhase.MANUAL_AUDIT_PENDING.wireValue().equals(task.getOperationalPhase())) {
            throw new BusinessRuleViolationException(
                    "Task must be in manual_audit_pending to record a decision (phase="
                            + task.getOperationalPhase()
                            + ")");
        }

        Map<String, Object> output =
                task.getOutputData() != null
                        ? new HashMap<>(task.getOutputData())
                        : new HashMap<>();
        @SuppressWarnings("unchecked")
        Map<String, Object> evidenceAudit =
                output.get("evidence_audit") instanceof Map<?, ?> m
                        ? new HashMap<>((Map<String, Object>) m)
                        : Map.of();
        String aiDecision =
                evidenceAudit.get("decision") != null
                        ? String.valueOf(evidenceAudit.get("decision"))
                        : null;
        Integer confidence = null;
        Object conf = evidenceAudit.get("confidence_score");
        if (conf instanceof Number n) {
            confidence = n.intValue();
        }

        ManualAuditDecisionDocument row = new ManualAuditDecisionDocument();
        row.setId(IdGenerator.newId());
        row.setTenantId(tenantOrDefault(tenantId));
        row.setTaskId(taskId);
        row.setWorkOrderId(task.getOrderId());
        row.setDecision(decision);
        row.setReason(reason.trim());
        row.setAiDecision(aiDecision);
        row.setConfidenceScore(confidence);
        row.setActor(actor != null && !actor.isBlank() ? actor.trim() : "auditor");
        row.setCreatedAt(Instant.now());
        decisionRepository.save(row);

        Map<String, Object> manualAudit = new LinkedHashMap<>();
        manualAudit.put("decision", decision);
        manualAudit.put("reason", reason.trim());
        manualAudit.put("actor", row.getActor());
        manualAudit.put("decided_at", row.getCreatedAt().toString());
        manualAudit.put("decision_id", row.getId());
        output.put("manual_audit", manualAudit);
        task.setOutputData(output);

        if (ManualAuditDecisionType.APPROVED.equals(decision)) {
            task.setOperationalPhase(OperationalPhase.EVIDENCE_UPLOADED.wireValue());
            task.setErrorMessage(null);
        } else if (ManualAuditDecisionType.REJECTED.equals(decision)) {
            task.setOperationalPhase(OperationalPhase.EXCEPTION.wireValue());
            task.setErrorMessage("Manual audit rejected: " + reason.trim());
        } else {
            // retake_requested — reopen evidence capture; next complete re-runs AI audit
            task.setOperationalPhase(OperationalPhase.EVIDENCE_UPLOADED.wireValue());
            task.setErrorMessage("Manual audit requested photo retake: " + reason.trim());
            // Clear prior AI pass/fail so completeTask runs a fresh audit
            output.remove("evidence_audit");
            // Keep manual_audit as retake so UI knows; completeTask treats only approved as skip
            task.setOutputData(output);
        }
        task.setUpdatedAt(Instant.now());
        taskRepository.save(task);

        notifyAssignee(task, decision, reason.trim());

        log.info(
                "Manual audit {} for task {} by {} (ai={})",
                decision,
                taskId,
                row.getActor(),
                aiDecision);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("decision", toDecisionMap(row));
        body.put("task_id", taskId);
        body.put("operational_phase", task.getOperationalPhase());
        body.put("status", task.getStatus());
        return body;
    }

    private void notifyAssignee(TaskInstanceDocument task, String decision, String reason) {
        String techId = task.getAssignedTechnicianId();
        if (techId == null || techId.isBlank()) {
            return;
        }
        notificationService.notifyManualAuditDecision(
                techId,
                task.getId(),
                task.getName(),
                task.getTenantId(),
                decision,
                reason);
    }

    private Map<String, Object> toQueueItem(TaskInstanceDocument task) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", task.getId());
        m.put("name", task.getName());
        m.put("status", task.getStatus());
        m.put("operational_phase", task.getOperationalPhase());
        m.put("order_id", task.getOrderId());
        m.put("process_instance_id", task.getProcessInstanceId());
        m.put("assigned_technician_id", task.getAssignedTechnicianId());
        m.put("error_message", task.getErrorMessage());
        m.put("updated_at", task.getUpdatedAt());
        Map<String, Object> output = task.getOutputData();
        if (output != null) {
            m.put("evidence_audit", output.get("evidence_audit"));
            m.put("manual_audit", output.get("manual_audit"));
            m.put("evidence", output.get("evidence"));
        }
        return m;
    }

    private static Map<String, Object> toDecisionMap(ManualAuditDecisionDocument d) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", d.getId());
        m.put("task_id", d.getTaskId());
        m.put("work_order_id", d.getWorkOrderId());
        m.put("decision", d.getDecision());
        m.put("reason", d.getReason());
        m.put("ai_decision", d.getAiDecision());
        m.put("confidence_score", d.getConfidenceScore());
        m.put("actor", d.getActor());
        m.put("created_at", d.getCreatedAt());
        return m;
    }

    private TaskInstanceDocument findTask(String taskId, String tenantId) {
        String tenant = tenantOrDefault(tenantId);
        return taskRepository
                .findById(taskId)
                .filter(t -> tenant.equals(t.getTenantId()) || t.getTenantId() == null)
                .orElseThrow(() -> new ResourceNotFoundException("Task instance not found"));
    }

    private static String tenantOrDefault(String tenantId) {
        return tenantId != null && !tenantId.isBlank() ? tenantId : "default";
    }
}
