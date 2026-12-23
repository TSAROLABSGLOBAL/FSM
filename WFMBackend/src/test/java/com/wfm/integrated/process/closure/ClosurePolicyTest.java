package com.wfm.integrated.process.closure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.config.InventoryIntegrationProperties;
import com.wfm.integrated.evidenceaudit.EvidenceAuditProperties;
import com.wfm.integrated.integration.testresult.TestResultMappingProperties;
import com.wfm.integrated.integration.testresult.TestResultMappingProperties.Mapping;
import com.wfm.integrated.integration.testresult.domain.ExternalTestResultDocument;
import com.wfm.integrated.integration.testresult.repository.ExternalTestResultRepository;
import com.wfm.integrated.inventory.domain.AssetReservationDocument;
import com.wfm.integrated.inventory.repository.AssetReservationRepository;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.evidence.EvidencePayload;
import com.wfm.integrated.process.evidence.EvidenceProperties;
import com.wfm.integrated.process.evidence.EvidenceValidationService;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ClosurePolicyTest {

    @Mock
    private AssetReservationRepository reservationRepository;

    @Mock
    private ExternalTestResultRepository externalTestResultRepository;

    @Mock
    private ClosureAuditService closureAuditService;

    private EvidenceValidationService evidenceValidationService;
    private ClosurePolicy policyEnabled;
    private TestResultMappingProperties mappings;

    @BeforeEach
    void setUp() {
        EvidenceProperties evidenceProps =
                new EvidenceProperties(true, List.of(), false, true, false, false, true);
        evidenceValidationService = new EvidenceValidationService(evidenceProps);
        policyEnabled = policy(true, false, true);
        mappings =
                new TestResultMappingProperties(
                        List.of(
                                new Mapping("OTDR", "fiber_acceptance_test", "otdr"),
                                new Mapping("OLTS", "fiber_acceptance_test", "olts"),
                                new Mapping("POWER_METER", "fiber_acceptance_test", "optical_power"),
                                new Mapping("optical_power", "fiber_acceptance_test", "optical_power")),
                        null);
    }

    @Test
    void disabled_assertIsNoOp() {
        ClosurePolicy disabled = policy(false, false, true);
        TaskInstanceDocument task = task("t1");
        disabled.assertReadyToComplete(task, "Install", EvidencePayload.empty(), Map.of());
        assertThat(task.getOperationalPhase()).isNotEqualTo("exception");
    }

    @Test
    void evidenceIncomplete_blocksWithReasonCode() {
        TaskInstanceDocument task = task("t1");
        Map<String, Object> output = new HashMap<>();
        assertThatThrownBy(
                        () ->
                                policyEnabled.assertReadyToComplete(
                                        task, "Install", EvidencePayload.empty(), output))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("EVIDENCE_INCOMPLETE");
        assertThat(task.getOperationalPhase()).isEqualTo("exception");
        @SuppressWarnings("unchecked")
        Map<String, Object> hold = (Map<String, Object>) task.getOutputData().get("closure_hold");
        assertThat(hold.get("reason_codes")).asList().contains("EVIDENCE_INCOMPLETE");
    }

    @Test
    void auditNotCleared_whenAuditEnabled() {
        ClosurePolicy withAudit =
                new ClosurePolicy(
                        new ClosurePolicyProperties(true, false, true, false, false, true, true, false),
                        evidenceValidationService,
                        new EvidenceAuditProperties(true, "local", null),
                        new InventoryIntegrationProperties(
                                "noop", new InventoryIntegrationProperties.Uim(null, null, null, null)),
                        reservationRepository,
                        null,
                        null,
                        null);

        TaskInstanceDocument task = task("t1");
        Map<String, Object> output = new HashMap<>();
        assertThatThrownBy(
                        () ->
                                withAudit.assertReadyToComplete(
                                        task, "Install", evidenceOk(), output))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("AUDIT_NOT_CLEARED");
    }

    @Test
    void manualApprove_clearsAuditGate() {
        ClosurePolicy withAudit =
                new ClosurePolicy(
                        new ClosurePolicyProperties(true, false, true, false, false, true, true, false),
                        evidenceValidationService,
                        new EvidenceAuditProperties(true, "local", null),
                        new InventoryIntegrationProperties(
                                "noop", new InventoryIntegrationProperties.Uim(null, null, null, null)),
                        reservationRepository,
                        null,
                        null,
                        null);

        TaskInstanceDocument task = task("t1");
        Map<String, Object> output = new HashMap<>();
        output.put("manual_audit", Map.of("decision", "approved"));
        withAudit.assertReadyToComplete(task, "Install", evidenceOk(), output);
        assertThat(task.getOperationalPhase()).isNotEqualTo("exception");
    }

    @Test
    void assetsNotReconciled_whenGateOn() {
        ClosurePolicy assetsOn = policy(true, true, false);
        AssetReservationDocument open = new AssetReservationDocument();
        open.setId("r1");
        open.setTaskId("t1");
        open.setStatus("reserved");
        when(reservationRepository.findByTaskIdOrderByCreatedAtDesc("t1")).thenReturn(List.of(open));

        TaskInstanceDocument task = task("t1");
        Map<String, Object> output = new HashMap<>();
        output.put("inventory_sync", Map.of("status", "skipped"));
        assertThatThrownBy(
                        () -> assetsOn.assertReadyToComplete(task, "Install", evidenceOk(), output))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("ASSETS_NOT_RECONCILED");
    }

    @Test
    void replaceEquipment_requiresFaultyReturnWhenAssetsGateOn() {
        ClosurePolicy assetsOn = policy(true, true, false);
        AssetReservationDocument installed = new AssetReservationDocument();
        installed.setId("r-new");
        installed.setTaskId("t-replace");
        installed.setWorkOrderId("wo-1");
        installed.setStatus("installed");
        installed.setCustodyStatus("installed");
        when(reservationRepository.findByWorkOrderIdOrderByCreatedAtDesc("wo-1"))
                .thenReturn(List.of(installed));

        TaskInstanceDocument task = task("t-replace");
        task.setTaskDefinitionId("replace_equipment");
        task.setOrderId("wo-1");
        Map<String, Object> output = new HashMap<>();
        output.put("inventory_sync", Map.of("status", "skipped"));
        assertThatThrownBy(
                        () ->
                                assetsOn.assertReadyToComplete(
                                        task, "Replace equipment", evidenceOk(), output))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("FAULTY_ASSET_NOT_RETURNED");
    }

    @Test
    void replaceEquipment_passesWhenFaultyReturned() {
        ClosurePolicy assetsOn =
                new ClosurePolicy(
                        new ClosurePolicyProperties(true, false, false, true, false, true, true, false),
                        evidenceValidationService,
                        new EvidenceAuditProperties(false, "local", null),
                        new InventoryIntegrationProperties(
                                "stub", new InventoryIntegrationProperties.Uim(null, null, null, null)),
                        reservationRepository,
                        null,
                        null,
                        null);
        AssetReservationDocument installed = new AssetReservationDocument();
        installed.setId("r-new");
        installed.setTaskId("t-replace");
        installed.setWorkOrderId("wo-1");
        installed.setStatus("installed");
        installed.setCustodyStatus("installed");
        AssetReservationDocument faulty = new AssetReservationDocument();
        faulty.setId("r-faulty");
        faulty.setTaskId("t-replace");
        faulty.setWorkOrderId("wo-1");
        faulty.setStatus("faulty_returned");
        faulty.setCustodyStatus("faulty_returned");
        when(reservationRepository.findByWorkOrderIdOrderByCreatedAtDesc("wo-1"))
                .thenReturn(List.of(installed, faulty));

        TaskInstanceDocument task = task("t-replace");
        task.setTaskDefinitionId("replace_equipment");
        task.setOrderId("wo-1");
        Map<String, Object> output = new HashMap<>();
        output.put("inventory_sync", Map.of("status", "skipped"));
        assetsOn.assertReadyToComplete(task, "Replace equipment", evidenceOk(), output);
        assertThat(task.getOperationalPhase()).isNotEqualTo("exception");
    }

    @Test
    void inventorySyncFailed_blocks() {
        ClosurePolicy inv =
                new ClosurePolicy(
                        new ClosurePolicyProperties(true, false, false, false, true, true, true, false),
                        evidenceValidationService,
                        new EvidenceAuditProperties(false, "local", null),
                        new InventoryIntegrationProperties(
                                "stub", new InventoryIntegrationProperties.Uim(null, null, null, null)),
                        reservationRepository,
                        null,
                        null,
                        null);

        TaskInstanceDocument task = task("t1");
        Map<String, Object> output = new HashMap<>();
        output.put("inventory_sync", Map.of("status", "failed"));
        assertThatThrownBy(() -> inv.assertReadyToComplete(task, "Install", evidenceOk(), output))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("INVENTORY_SYNC_FAILED");
    }

    @Test
    void waivedTasks_countAsTerminalWhenAllowed() {
        TaskInstanceDocument a = task("a");
        a.setStatus("completed");
        TaskInstanceDocument b = task("b");
        b.setStatus("waived");
        assertThat(policyEnabled.areTasksTerminalForClose(List.of(a, b))).isTrue();
    }

    @Test
    void openSibling_blocksProcessClose() {
        TaskInstanceDocument a = task("a");
        a.setStatus("completed");
        TaskInstanceDocument b = task("b");
        b.setStatus("in_progress");
        assertThat(policyEnabled.areTasksTerminalForClose(List.of(a, b))).isFalse();
    }

    @Test
    void externalResultsOptional_doesNotBlockWhenFlagOff() {
        ClosurePolicy optional = externalPolicy(true, false);
        TaskInstanceDocument task = acceptanceTask("t-acc", "wo-1");
        optional.assertReadyToComplete(task, "Install", evidenceOk(), new HashMap<>());
        assertThat(task.getOperationalPhase()).isNotEqualTo("exception");
    }

    @Test
    void externalResultsPassed_allowsAcceptanceClose() {
        ClosurePolicy required = externalPolicy(true, true);
        TaskInstanceDocument task = acceptanceTask("t-acc", "wo-1");
        when(externalTestResultRepository.findByWorkOrderIdOrderByMeasuredAtDesc("wo-1"))
                .thenReturn(List.of(
                        linkedResult("r-otdr", "wo-1", "t-acc", "OTDR", "otdr", "passed"),
                        linkedResult("r-olts", "wo-1", "t-acc", "OLTS", "olts", "passed"),
                        linkedResult("r-pwr", "wo-1", "t-acc", "POWER_METER", "optical_power", "passed")));

        required.assertReadyToComplete(task, "Install", evidenceOk(), new HashMap<>());
        assertThat(task.getOperationalPhase()).isNotEqualTo("exception");
        verify(closureAuditService)
                .recordValidation(eq("default"), eq("wo-1"), eq("t-acc"), any(), any());
    }

    @Test
    void externalResultsMissing_blocksWithClearMessage() {
        ClosurePolicy required = externalPolicy(true, true);
        TaskInstanceDocument task = acceptanceTask("t-acc", "wo-1");
        when(externalTestResultRepository.findByWorkOrderIdOrderByMeasuredAtDesc("wo-1"))
                .thenReturn(List.of(linkedResult("r-otdr", "wo-1", "t-acc", "OTDR", "otdr", "passed")));

        Map<String, Object> output = new HashMap<>();
        assertThatThrownBy(() -> required.assertReadyToComplete(task, "Install", evidenceOk(), output))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("EXTERNAL_RESULT_MISSING")
                .hasMessageContaining("OLTS")
                .hasMessageContaining("wo-1")
                .hasMessageContaining("t-acc");
        assertThat(task.getOperationalPhase()).isEqualTo("exception");
        @SuppressWarnings("unchecked")
        Map<String, Object> hold = (Map<String, Object>) task.getOutputData().get("closure_hold");
        assertThat(hold.get("reason_codes")).asList().contains("EXTERNAL_RESULT_MISSING");
    }

    @Test
    void externalResultsFailed_blocks() {
        ClosurePolicy required = externalPolicy(true, true);
        TaskInstanceDocument task = acceptanceTask("t-acc", "wo-1");
        when(externalTestResultRepository.findByWorkOrderIdOrderByMeasuredAtDesc("wo-1"))
                .thenReturn(List.of(
                        linkedResult("r-otdr", "wo-1", "t-acc", "OTDR", "otdr", "failed"),
                        linkedResult("r-olts", "wo-1", "t-acc", "OLTS", "olts", "passed"),
                        linkedResult("r-pwr", "wo-1", "t-acc", "POWER_METER", "optical_power", "passed")));

        assertThatThrownBy(
                        () -> required.assertReadyToComplete(task, "Install", evidenceOk(), new HashMap<>()))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("EXTERNAL_RESULT_FAILED")
                .hasMessageContaining("r-otdr")
                .hasMessageContaining("failed");
    }

    @Test
    void externalResultsError_blocksUntilResolved() {
        ClosurePolicy required = externalPolicy(true, true);
        TaskInstanceDocument task = acceptanceTask("t-acc", "wo-1");
        when(externalTestResultRepository.findByWorkOrderIdOrderByMeasuredAtDesc("wo-1"))
                .thenReturn(List.of(
                        linkedResult("r-otdr", "wo-1", "t-acc", "OTDR", "otdr", "error"),
                        linkedResult("r-olts", "wo-1", "t-acc", "OLTS", "olts", "passed"),
                        linkedResult("r-pwr", "wo-1", "t-acc", "POWER_METER", "optical_power", "passed")));

        assertThatThrownBy(
                        () -> required.assertReadyToComplete(task, "Install", evidenceOk(), new HashMap<>()))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("EXTERNAL_RESULT_FAILED")
                .hasMessageContaining("error")
                .hasMessageContaining("resolved");
    }

    @Test
    void externalResultsWrongTaskOrUnlinked_treatedAsMissing() {
        ClosurePolicy required = externalPolicy(true, true);
        TaskInstanceDocument task = acceptanceTask("t-acc", "wo-1");
        ExternalTestResultDocument wrongTask =
                linkedResult("r-otdr", "wo-1", "other-task", "OTDR", "otdr", "passed");
        ExternalTestResultDocument pending =
                linkedResult("r-olts", "wo-1", "t-acc", "OLTS", "olts", "passed");
        pending.setLinkStatus("pending_task");
        when(externalTestResultRepository.findByWorkOrderIdOrderByMeasuredAtDesc("wo-1"))
                .thenReturn(List.of(
                        wrongTask,
                        pending,
                        linkedResult("r-pwr", "wo-1", "t-acc", "POWER_METER", "optical_power", "passed")));

        assertThatThrownBy(
                        () -> required.assertReadyToComplete(task, "Install", evidenceOk(), new HashMap<>()))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("EXTERNAL_RESULT_MISSING");
    }

    @Test
    void nonAcceptanceTask_skipsExternalResultGate() {
        ClosurePolicy required = externalPolicy(true, true);
        TaskInstanceDocument task = task("t-install");
        task.setTaskDefinitionId("install_fibre");
        task.setOrderId("wo-1");
        required.assertReadyToComplete(task, "Install", evidenceOk(), new HashMap<>());
        assertThat(task.getOperationalPhase()).isNotEqualTo("exception");
    }

    @Test
    void workOrderClose_blockedWhenAcceptanceResultsMissing() {
        ClosurePolicy required = externalPolicy(true, true);
        TaskInstanceDocument task = acceptanceTask("t-acc", "wo-1");
        when(externalTestResultRepository.findByWorkOrderIdOrderByMeasuredAtDesc("wo-1"))
                .thenReturn(List.of());

        ClosureEvaluation eval = required.evaluateWorkOrderClose("wo-1", List.of(task));
        assertThat(eval.allowed()).isFalse();
        assertThat(eval.reasonCodes()).contains(ClosureReasonCode.EXTERNAL_RESULT_MISSING);
        verify(closureAuditService).recordValidation(eq("default"), eq("wo-1"), eq(null), any(), any());
    }

    @Test
    void existingEvidenceGate_stillBlocksWhenExternalResultsRequired() {
        ClosurePolicy required = externalPolicy(true, true);
        TaskInstanceDocument task = task("t1");
        assertThatThrownBy(
                        () ->
                                required.assertReadyToComplete(
                                        task, "Install", EvidencePayload.empty(), new HashMap<>()))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("EVIDENCE_INCOMPLETE");
    }

    private ClosurePolicy policy(boolean enabled, boolean requireAssets, boolean requireInventory) {
        return new ClosurePolicy(
                new ClosurePolicyProperties(
                        enabled, true, true, requireAssets, requireInventory, true, true, false),
                evidenceValidationService,
                new EvidenceAuditProperties(false, "local", null),
                new InventoryIntegrationProperties(
                        requireAssets || requireInventory ? "stub" : "noop",
                        new InventoryIntegrationProperties.Uim(null, null, null, null)),
                reservationRepository,
                null,
                null,
                null);
    }

    private ClosurePolicy externalPolicy(boolean enabled, boolean requireExternalResults) {
        return new ClosurePolicy(
                new ClosurePolicyProperties(
                        enabled, true, false, false, false, true, true, requireExternalResults),
                evidenceValidationService,
                new EvidenceAuditProperties(false, "local", null),
                new InventoryIntegrationProperties(
                        "noop", new InventoryIntegrationProperties.Uim(null, null, null, null)),
                reservationRepository,
                externalTestResultRepository,
                mappings,
                closureAuditService);
    }

    private static TaskInstanceDocument acceptanceTask(String id, String orderId) {
        TaskInstanceDocument doc = task(id);
        doc.setOrderId(orderId);
        doc.setTaskDefinitionId("fiber_acceptance_test");
        doc.setName("Fiber acceptance test");
        return doc;
    }

    private static ExternalTestResultDocument linkedResult(
            String externalResultId,
            String workOrderId,
            String taskId,
            String testType,
            String slot,
            String status) {
        ExternalTestResultDocument result = new ExternalTestResultDocument();
        result.setId(externalResultId);
        result.setExternalResultId(externalResultId);
        result.setWorkOrderId(workOrderId);
        result.setTaskId(taskId);
        result.setTestType(testType);
        result.setEvidenceSlot(slot);
        result.setStatus(status);
        result.setLinkStatus("linked");
        result.setMeasuredAt(Instant.now());
        return result;
    }

    private static TaskInstanceDocument task(String id) {
        TaskInstanceDocument doc = new TaskInstanceDocument();
        doc.setId(id);
        doc.setTenantId("default");
        doc.setStatus("in_progress");
        doc.setOperationalPhase("evidence_uploaded");
        doc.setCreatedAt(Instant.now());
        doc.setUpdatedAt(Instant.now());
        return doc;
    }

    private static EvidencePayload evidenceOk() {
        return EvidencePayload.fromOutputData(
                Map.of(
                        "evidence",
                        Map.of(
                                "installed_serials",
                                List.of("SN-1"),
                                "customer_acknowledgement",
                                Map.of("acknowledged", true, "name", "Pat"))));
    }
}
