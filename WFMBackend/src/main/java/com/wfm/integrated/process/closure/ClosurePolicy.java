package com.wfm.integrated.process.closure;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.config.InventoryIntegrationProperties;
import com.wfm.integrated.evidenceaudit.EvidenceAuditProperties;
import com.wfm.integrated.integration.testresult.TestResultMappingProperties;
import com.wfm.integrated.integration.testresult.TestResultMappingProperties.Mapping;
import com.wfm.integrated.integration.testresult.domain.ExternalTestResultDocument;
import com.wfm.integrated.integration.testresult.dto.TestResultDtos.LinkStatus;
import com.wfm.integrated.integration.testresult.repository.ExternalTestResultRepository;
import com.wfm.integrated.inventory.domain.AssetReservationDocument;
import com.wfm.integrated.inventory.repository.AssetReservationRepository;
import com.wfm.integrated.manualaudit.ManualAuditDecisionType;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.evidence.EvidencePayload;
import com.wfm.integrated.process.evidence.EvidenceValidationService;
import com.wfm.integrated.process.phase.OperationalPhase;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Central closure gates for task complete and process/order close. Off by default
 * ({@code wfm.fsm.closure.enabled=false}); when enabled, failures hold the task in
 * {@code exception} with {@code output_data.closure_hold.reason_codes}.
 */
@Service
public class ClosurePolicy {

    private static final Set<String> BASE_TERMINAL =
            Set.of("completed", "cancelled", "failed", "rejected");

    private static final Set<String> RECONCILED_STATUS =
            Set.of("consumed", "returned_synced", "faulty_returned_synced", "released", "unavailable");

    private static final Set<String> RECONCILED_CUSTODY =
            Set.of("installed", "returned", "unavailable", "faulty_returned");

    private static final Set<String> REPLACEMENT_TASK_IDS = Set.of("replace_equipment");

    private final ClosurePolicyProperties properties;
    private final EvidenceValidationService evidenceValidationService;
    private final EvidenceAuditProperties evidenceAuditProperties;
    private final InventoryIntegrationProperties inventoryProperties;
    private final AssetReservationRepository reservationRepository;
    private final ExternalTestResultRepository externalTestResultRepository;
    private final TestResultMappingProperties testResultMappings;
    private final ClosureAuditService closureAuditService;

    public ClosurePolicy(
            ClosurePolicyProperties properties,
            EvidenceValidationService evidenceValidationService,
            @Autowired(required = false) EvidenceAuditProperties evidenceAuditProperties,
            InventoryIntegrationProperties inventoryProperties,
            AssetReservationRepository reservationRepository,
            @Autowired(required = false) ExternalTestResultRepository externalTestResultRepository,
            @Autowired(required = false) TestResultMappingProperties testResultMappings,
            @Autowired(required = false) ClosureAuditService closureAuditService) {
        this.properties = properties;
        this.evidenceValidationService = evidenceValidationService;
        this.evidenceAuditProperties = evidenceAuditProperties;
        this.inventoryProperties = inventoryProperties;
        this.reservationRepository = reservationRepository;
        this.externalTestResultRepository = externalTestResultRepository;
        this.testResultMappings = testResultMappings;
        this.closureAuditService = closureAuditService;
    }

    public boolean isEnabled() {
        return properties.enabled();
    }

    public ClosurePolicyProperties properties() {
        return properties;
    }

    /**
     * Final gates after evidence/audit/inventory side-effects. When blocked, persists
     * {@code exception} + {@code closure_hold} and throws 409.
     */
    public void assertReadyToComplete(
            TaskInstanceDocument task,
            String activityType,
            EvidencePayload evidence,
            Map<String, Object> outputData) {
        if (!properties.enabled()) {
            return;
        }
        ClosureEvaluation eval = evaluateTaskComplete(task, activityType, evidence, outputData);
        recordAudit(task, eval, "task_complete");
        if (eval.allowed()) {
            return;
        }
        Map<String, Object> output =
                outputData != null ? new HashMap<>(outputData) : new HashMap<>();
        Map<String, Object> hold = new LinkedHashMap<>();
        hold.put(
                "reason_codes",
                eval.reasonCodes().stream().map(Enum::name).toList());
        hold.put("message", eval.message());
        hold.put("held_at", Instant.now().toString());
        output.put("closure_hold", hold);

        task.setOperationalPhase(OperationalPhase.EXCEPTION.wireValue());
        task.setErrorMessage(eval.message());
        task.setOutputData(output);
        task.setUpdatedAt(Instant.now());

        throw new BusinessRuleViolationException(
                "Closure gate blocked completion: "
                        + eval.message()
                        + " ["
                        + String.join(", ", eval.reasonCodes().stream().map(Enum::name).toList())
                        + "]");
    }

    public ClosureEvaluation evaluateTaskComplete(
            TaskInstanceDocument task,
            String activityType,
            EvidencePayload evidence,
            Map<String, Object> outputData) {
        List<ClosureReasonCode> codes = new ArrayList<>();
        List<String> details = new ArrayList<>();

        if (properties.requireEvidence()) {
            try {
                evidenceValidationService.validateForCompletion(activityType, evidence);
            } catch (BusinessRuleViolationException ex) {
                codes.add(ClosureReasonCode.EVIDENCE_INCOMPLETE);
                details.add(ex.getMessage());
            }
        }

        if (properties.requireAuditClearance()) {
            ClosureReasonCode auditCode = evaluateAuditClearance(outputData);
            if (auditCode != null) {
                codes.add(auditCode);
                details.add(
                        auditCode == ClosureReasonCode.MANUAL_AUDIT_REJECTED
                                ? "Manual audit rejected"
                                : "Evidence AI audit not cleared (PASS or manual approve required)");
            }
        }

        if (properties.requireAssetsReconciled() && inventoryProperties.isEnabled()) {
            List<AssetReservationDocument> scope = reservationsForTask(task);
            List<AssetReservationDocument> open =
                    scope.stream().filter(r -> !isAssetReconciled(r)).toList();
            if (!open.isEmpty()) {
                codes.add(ClosureReasonCode.ASSETS_NOT_RECONCILED);
                details.add(open.size() + " asset reservation(s) not reconciled");
            }
            if (isReplacementTask(task) && !hasFaultyReturn(task)) {
                codes.add(ClosureReasonCode.FAULTY_ASSET_NOT_RETURNED);
                details.add("Faulty asset return required for equipment replacement");
            }
        }

        if (properties.requireInventorySync() && inventoryProperties.isEnabled()) {
            ClosureReasonCode inv = evaluateInventorySync(outputData);
            if (inv != null) {
                codes.add(inv);
                details.add(
                        inv == ClosureReasonCode.INVENTORY_SYNC_FAILED
                                ? "Inventory sync failed"
                                : "Inventory sync pending");
            }
        }

        if (properties.requireExternalResults()) {
            evaluateExternalResultsForTask(task, codes, details);
        }

        if (codes.isEmpty()) {
            return ClosureEvaluation.ok();
        }
        return ClosureEvaluation.blocked(distinct(codes), String.join("; ", details));
    }

    /**
     * Work-order close gate. When external results are required, every mapped acceptance task on
     * the order must have its required results linked and passed.
     */
    public ClosureEvaluation evaluateWorkOrderClose(String workOrderId, List<TaskInstanceDocument> tasks) {
        if (!properties.enabled() || !properties.requireExternalResults()) {
            return ClosureEvaluation.ok();
        }
        List<ClosureReasonCode> codes = new ArrayList<>();
        List<String> details = new ArrayList<>();
        List<TaskInstanceDocument> scoped = tasks != null ? tasks : List.of();
        boolean anyMapped = false;
        for (TaskInstanceDocument task : scoped) {
            if (task == null || requiredSlots(task.getTaskDefinitionId()).isEmpty()) {
                continue;
            }
            anyMapped = true;
            evaluateExternalResultsForTask(task, codes, details);
        }
        if (!anyMapped && workOrderId != null && !workOrderId.isBlank()) {
            // No mapped task on the order: nothing to require.
            ClosureEvaluation ok = ClosureEvaluation.ok();
            recordWorkOrderAudit(workOrderId, scoped, ok);
            return ok;
        }
        ClosureEvaluation eval =
                codes.isEmpty()
                        ? ClosureEvaluation.ok()
                        : ClosureEvaluation.blocked(distinct(codes), String.join("; ", details));
        recordWorkOrderAudit(workOrderId, scoped, eval);
        return eval;
    }

    public boolean allowsWorkOrderClose(String workOrderId, List<TaskInstanceDocument> tasks) {
        return evaluateWorkOrderClose(workOrderId, tasks).allowed();
    }

    /** Process/order close: all tasks terminal (completed/cancelled/failed/rejected[/waived]). */
    public boolean areTasksTerminalForClose(List<TaskInstanceDocument> tasks) {
        if (tasks == null || tasks.isEmpty()) {
            return true;
        }
        if (!properties.enabled() || !properties.requireSiblingTasksTerminal()) {
            return tasks.stream().allMatch(t -> BASE_TERMINAL.contains(normalize(t.getStatus())));
        }
        return tasks.stream().allMatch(this::isTerminalForClose);
    }

    public boolean isTerminalForClose(TaskInstanceDocument task) {
        String status = normalize(task.getStatus());
        if (BASE_TERMINAL.contains(status)) {
            return true;
        }
        return properties.allowWaivedTasks() && "waived".equals(status);
    }

    private void evaluateExternalResultsForTask(
            TaskInstanceDocument task, List<ClosureReasonCode> codes, List<String> details) {
        if (task == null) {
            return;
        }
        List<RequiredSlot> required = requiredSlots(task.getTaskDefinitionId());
        if (required.isEmpty()) {
            if (mappingsConfigured()) {
                return;
            }
            required = List.of(RequiredSlot.any());
        }
        String workOrderId = task.getOrderId();
        String taskId = task.getId();
        if (workOrderId == null || workOrderId.isBlank() || taskId == null || taskId.isBlank()) {
            codes.add(ClosureReasonCode.EXTERNAL_RESULT_MISSING);
            details.add(
                    "External test results cannot be verified: work order or task id is missing");
            return;
        }
        if (externalTestResultRepository == null) {
            codes.add(ClosureReasonCode.EXTERNAL_RESULT_MISSING);
            details.add("External test results are required but the result store is unavailable");
            return;
        }

        List<ExternalTestResultDocument> orderResults =
                externalTestResultRepository.findByWorkOrderIdOrderByMeasuredAtDesc(workOrderId);
        for (RequiredSlot slot : required) {
            ExternalTestResultDocument match = latestLinkedResult(orderResults, taskId, workOrderId, slot);
            if (match == null) {
                codes.add(ClosureReasonCode.EXTERNAL_RESULT_MISSING);
                details.add(
                        "External test result missing for "
                                + slot.label()
                                + " on work order "
                                + workOrderId
                                + " and task "
                                + taskId);
                continue;
            }
            String status = normalize(match.getStatus());
            if ("passed".equals(status)) {
                continue;
            }
            codes.add(ClosureReasonCode.EXTERNAL_RESULT_FAILED);
            if ("error".equals(status)) {
                details.add(
                        "External test result "
                                + resultLabel(match)
                                + " is in error and must be resolved before closure");
            } else {
                details.add(
                        "External test result "
                                + resultLabel(match)
                                + " failed"
                                + (status.isBlank() ? "" : " (status=" + match.getStatus() + ")"));
            }
        }
    }

    private ExternalTestResultDocument latestLinkedResult(
            List<ExternalTestResultDocument> orderResults,
            String taskId,
            String workOrderId,
            RequiredSlot slot) {
        if (orderResults == null) {
            return null;
        }
        for (ExternalTestResultDocument result : orderResults) {
            if (result == null) {
                continue;
            }
            if (!workOrderId.equals(result.getWorkOrderId())) {
                continue;
            }
            if (!taskId.equals(result.getTaskId())) {
                continue;
            }
            if (!LinkStatus.LINKED.value().equals(normalize(result.getLinkStatus()))) {
                continue;
            }
            if (slot.matches(result)) {
                return result;
            }
        }
        return null;
    }

    private boolean mappingsConfigured() {
        return testResultMappings != null
                && testResultMappings.mappings() != null
                && !testResultMappings.mappings().isEmpty();
    }

    private List<RequiredSlot> requiredSlots(String taskDefinitionId) {
        if (testResultMappings == null || taskDefinitionId == null || taskDefinitionId.isBlank()) {
            return List.of();
        }
        List<Mapping> mappings = testResultMappings.forTaskDefinition(taskDefinitionId);
        if (mappings.isEmpty()) {
            return List.of();
        }
        Map<String, RequiredSlot> bySlot = new LinkedHashMap<>();
        for (Mapping mapping : mappings) {
            String slotKey = mapping.evidenceSlot().trim().toLowerCase(Locale.ROOT);
            bySlot.computeIfAbsent(slotKey, key -> new RequiredSlot(mapping.evidenceSlot(), new ArrayList<>()))
                    .testTypes()
                    .add(mapping.testType());
        }
        return List.copyOf(bySlot.values());
    }

    private void recordAudit(TaskInstanceDocument task, ClosureEvaluation eval, String scope) {
        if (closureAuditService == null || task == null) {
            return;
        }
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("scope", scope);
        details.put("taskDefinitionId", task.getTaskDefinitionId());
        details.put("requireExternalResults", properties.requireExternalResults());
        closureAuditService.recordValidation(
                task.getTenantId(), task.getOrderId(), task.getId(), eval, details);
    }

    private void recordWorkOrderAudit(
            String workOrderId, List<TaskInstanceDocument> tasks, ClosureEvaluation eval) {
        if (closureAuditService == null) {
            return;
        }
        String tenantId =
                tasks.stream()
                        .filter(t -> t != null && t.getTenantId() != null)
                        .map(TaskInstanceDocument::getTenantId)
                        .findFirst()
                        .orElse("default");
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("scope", "work_order_close");
        details.put("requireExternalResults", properties.requireExternalResults());
        closureAuditService.recordValidation(tenantId, workOrderId, null, eval, details);
    }

    private ClosureReasonCode evaluateAuditClearance(Map<String, Object> outputData) {
        String manual = readManualDecision(outputData);
        if (ManualAuditDecisionType.REJECTED.equals(manual)) {
            return ClosureReasonCode.MANUAL_AUDIT_REJECTED;
        }
        if (ManualAuditDecisionType.APPROVED.equals(manual)) {
            return null;
        }
        if (evidenceAuditProperties == null || !evidenceAuditProperties.enabled()) {
            return null;
        }
        Object raw = outputData != null ? outputData.get("evidence_audit") : null;
        if (!(raw instanceof Map<?, ?> audit)) {
            return ClosureReasonCode.AUDIT_NOT_CLEARED;
        }
        Object decision = audit.get("decision");
        if (decision != null && "PASS".equalsIgnoreCase(String.valueOf(decision))) {
            return null;
        }
        return ClosureReasonCode.AUDIT_NOT_CLEARED;
    }

    @SuppressWarnings("unchecked")
    private static ClosureReasonCode evaluateInventorySync(Map<String, Object> outputData) {
        if (outputData == null) {
            return ClosureReasonCode.INVENTORY_SYNC_PENDING;
        }
        Object raw = outputData.get("inventory_sync");
        if (!(raw instanceof Map<?, ?> sync)) {
            // No sync payload: treat as pending only when caller expected sync to run
            return ClosureReasonCode.INVENTORY_SYNC_PENDING;
        }
        String status = sync.get("status") != null ? String.valueOf(sync.get("status")) : "";
        if ("synced".equalsIgnoreCase(status) || "skipped".equalsIgnoreCase(status)) {
            return null;
        }
        if ("failed".equalsIgnoreCase(status)) {
            return ClosureReasonCode.INVENTORY_SYNC_FAILED;
        }
        return ClosureReasonCode.INVENTORY_SYNC_PENDING;
    }

    private static boolean isAssetReconciled(AssetReservationDocument row) {
        String status = nullToEmpty(row.getStatus()).toLowerCase(Locale.ROOT);
        String custody = nullToEmpty(row.getCustodyStatus()).toLowerCase(Locale.ROOT);
        if (RECONCILED_STATUS.contains(status)) {
            return true;
        }
        if (RECONCILED_CUSTODY.contains(custody)) {
            return true;
        }
        return "synced".equalsIgnoreCase(nullToEmpty(row.getSyncStatus()));
    }

    private boolean hasFaultyReturn(TaskInstanceDocument task) {
        return reservationsForTask(task).stream()
                .anyMatch(
                        r -> {
                            String status = nullToEmpty(r.getStatus()).toLowerCase(Locale.ROOT);
                            String custody =
                                    nullToEmpty(r.getCustodyStatus()).toLowerCase(Locale.ROOT);
                            return status.contains("faulty_returned")
                                    || "faulty_returned".equals(custody);
                        });
    }

    private List<AssetReservationDocument> reservationsForTask(TaskInstanceDocument task) {
        if (task.getOrderId() != null && !task.getOrderId().isBlank()) {
            return reservationRepository.findByWorkOrderIdOrderByCreatedAtDesc(task.getOrderId());
        }
        return reservationRepository.findByTaskIdOrderByCreatedAtDesc(task.getId());
    }

    private static boolean isReplacementTask(TaskInstanceDocument task) {
        String def =
                task.getTaskDefinitionId() != null
                        ? task.getTaskDefinitionId().trim().toLowerCase(Locale.ROOT)
                        : "";
        String bpmn =
                task.getBpmnTaskId() != null
                        ? task.getBpmnTaskId().trim().toLowerCase(Locale.ROOT)
                        : "";
        String name = task.getName() != null ? task.getName().trim().toLowerCase(Locale.ROOT) : "";
        return REPLACEMENT_TASK_IDS.contains(def)
                || REPLACEMENT_TASK_IDS.contains(bpmn)
                || name.contains("replace equipment");
    }

    @SuppressWarnings("unchecked")
    private static String readManualDecision(Map<String, Object> outputData) {
        if (outputData == null) {
            return null;
        }
        Object raw = outputData.get("manual_audit");
        if (!(raw instanceof Map<?, ?> map)) {
            return null;
        }
        Object decision = map.get("decision");
        return decision != null ? ManualAuditDecisionType.normalize(String.valueOf(decision)) : null;
    }

    private static List<ClosureReasonCode> distinct(List<ClosureReasonCode> codes) {
        return List.copyOf(new LinkedHashSet<>(codes));
    }

    private static String resultLabel(ExternalTestResultDocument result) {
        String type = result.getTestType() != null ? result.getTestType() : "unknown";
        String id =
                result.getExternalResultId() != null ? result.getExternalResultId() : result.getId();
        return id + " (" + type + ")";
    }

    private static String normalize(String status) {
        return status == null ? "" : status.trim().toLowerCase(Locale.ROOT);
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }

    private record RequiredSlot(String evidenceSlot, List<String> testTypes) {
        static RequiredSlot any() {
            return new RequiredSlot(null, List.of());
        }

        boolean matches(ExternalTestResultDocument result) {
            if (evidenceSlot == null && testTypes.isEmpty()) {
                return result != null;
            }
            if (result.getEvidenceSlot() != null
                    && evidenceSlot != null
                    && evidenceSlot.equalsIgnoreCase(result.getEvidenceSlot().trim())) {
                return true;
            }
            if (result.getTestType() == null) {
                return false;
            }
            return testTypes.stream().anyMatch(type -> type.equalsIgnoreCase(result.getTestType().trim()));
        }

        String label() {
            if (evidenceSlot == null && testTypes.isEmpty()) {
                return "any test type";
            }
            if (testTypes.size() == 1) {
                return testTypes.get(0) + " (" + evidenceSlot + ")";
            }
            return String.join("/", testTypes) + " (" + evidenceSlot + ")";
        }
    }
}
