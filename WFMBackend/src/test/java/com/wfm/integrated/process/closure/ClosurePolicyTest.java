package com.wfm.integrated.process.closure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.config.InventoryIntegrationProperties;
import com.wfm.integrated.evidenceaudit.EvidenceAuditProperties;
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

    private EvidenceValidationService evidenceValidationService;
    private ClosurePolicy policyEnabled;

    @BeforeEach
    void setUp() {
        EvidenceProperties evidenceProps =
                new EvidenceProperties(true, List.of(), false, true, false, false, true);
        evidenceValidationService = new EvidenceValidationService(evidenceProps);
        policyEnabled = policy(true, false, true);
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
                        new ClosurePolicyProperties(true, false, true, false, false, true, true),
                        evidenceValidationService,
                        new EvidenceAuditProperties(true, "local", null),
                        new InventoryIntegrationProperties(
                                "noop", new InventoryIntegrationProperties.Uim(null, null, null, null)),
                        reservationRepository);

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
                        new ClosurePolicyProperties(true, false, true, false, false, true, true),
                        evidenceValidationService,
                        new EvidenceAuditProperties(true, "local", null),
                        new InventoryIntegrationProperties(
                                "noop", new InventoryIntegrationProperties.Uim(null, null, null, null)),
                        reservationRepository);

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
                        new ClosurePolicyProperties(true, false, false, true, false, true, true),
                        evidenceValidationService,
                        new EvidenceAuditProperties(false, "local", null),
                        new InventoryIntegrationProperties(
                                "stub", new InventoryIntegrationProperties.Uim(null, null, null, null)),
                        reservationRepository);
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
                        new ClosurePolicyProperties(true, false, false, false, true, true, true),
                        evidenceValidationService,
                        new EvidenceAuditProperties(false, "local", null),
                        new InventoryIntegrationProperties(
                                "stub", new InventoryIntegrationProperties.Uim(null, null, null, null)),
                        reservationRepository);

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

    private ClosurePolicy policy(boolean enabled, boolean requireAssets, boolean requireInventory) {
        return new ClosurePolicy(
                new ClosurePolicyProperties(
                        enabled, true, true, requireAssets, requireInventory, true, true),
                evidenceValidationService,
                new EvidenceAuditProperties(false, "local", null),
                new InventoryIntegrationProperties(
                        requireAssets || requireInventory ? "stub" : "noop",
                        new InventoryIntegrationProperties.Uim(null, null, null, null)),
                reservationRepository);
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
