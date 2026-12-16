package com.wfm.integrated.manualaudit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.manualaudit.domain.ManualAuditDecisionDocument;
import com.wfm.integrated.manualaudit.repository.ManualAuditDecisionRepository;
import com.wfm.integrated.notification.service.NotificationService;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ManualAuditServiceTest {

    @Mock
    private TaskInstanceRepository taskRepository;

    @Mock
    private ManualAuditDecisionRepository decisionRepository;

    @Mock
    private NotificationService notificationService;

    private ManualAuditService service;

    @BeforeEach
    void setUp() {
        service = new ManualAuditService(taskRepository, decisionRepository, notificationService);
    }

    @Test
    void listQueue_returnsManualAuditPendingTasks() {
        TaskInstanceDocument task = pendingTask("t1");
        when(taskRepository.findByTenantIdAndOperationalPhase("default", "manual_audit_pending"))
                .thenReturn(List.of(task));

        List<Map<String, Object>> items = service.listQueue("default");
        assertThat(items).hasSize(1);
        assertThat(items.get(0).get("id")).isEqualTo("t1");
        assertThat(items.get(0).get("evidence_audit")).isInstanceOf(Map.class);
    }

    @Test
    void decide_requiresReason() {
        assertThatThrownBy(() -> service.decide("t1", "default", "approved", "  ", "auditor"))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("reason");
    }

    @Test
    void approve_setsEvidenceUploadedAndNotifies() {
        TaskInstanceDocument task = pendingTask("t1");
        when(taskRepository.findById("t1")).thenReturn(Optional.of(task));
        when(taskRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(decisionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var result = service.decide("t1", "default", "approved", "Looks good", "auditor@wfm.com");

        assertThat(result.get("operational_phase")).isEqualTo("evidence_uploaded");
        assertThat(task.getOperationalPhase()).isEqualTo("evidence_uploaded");
        assertThat(task.getErrorMessage()).isNull();
        @SuppressWarnings("unchecked")
        Map<String, Object> manual = (Map<String, Object>) task.getOutputData().get("manual_audit");
        assertThat(manual.get("decision")).isEqualTo("approved");

        ArgumentCaptor<ManualAuditDecisionDocument> captor =
                ArgumentCaptor.forClass(ManualAuditDecisionDocument.class);
        verify(decisionRepository).save(captor.capture());
        assertThat(captor.getValue().getDecision()).isEqualTo("approved");
        assertThat(captor.getValue().getAiDecision()).isEqualTo("LOW_CONFIDENCE");

        verify(notificationService)
                .notifyManualAuditDecision(
                        eq("tech-1"),
                        eq("t1"),
                        eq("Install ONT"),
                        eq("default"),
                        eq("approved"),
                        eq("Looks good"));
    }

    @Test
    void reject_setsExceptionPhase() {
        TaskInstanceDocument task = pendingTask("t1");
        when(taskRepository.findById("t1")).thenReturn(Optional.of(task));
        when(taskRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(decisionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.decide("t1", "default", "rejected", "Serial unreadable", "auditor");

        assertThat(task.getOperationalPhase()).isEqualTo("exception");
        assertThat(task.getErrorMessage()).contains("rejected");
    }

    @Test
    void retake_clearsEvidenceAuditAndReopensCapture() {
        TaskInstanceDocument task = pendingTask("t1");
        when(taskRepository.findById("t1")).thenReturn(Optional.of(task));
        when(taskRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(decisionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.decide("t1", "default", "retake_requested", "Blurry label", "auditor");

        assertThat(task.getOperationalPhase()).isEqualTo("evidence_uploaded");
        assertThat(task.getOutputData().get("evidence_audit")).isNull();
        assertThat(((Map<?, ?>) task.getOutputData().get("manual_audit")).get("decision"))
                .isEqualTo("retake_requested");
    }

    @Test
    void decide_rejectsWhenNotInQueue() {
        TaskInstanceDocument task = pendingTask("t1");
        task.setOperationalPhase("in_progress");
        when(taskRepository.findById("t1")).thenReturn(Optional.of(task));

        assertThatThrownBy(() -> service.decide("t1", "default", "approved", "ok", "a"))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("manual_audit_pending");
    }

    private static TaskInstanceDocument pendingTask(String id) {
        TaskInstanceDocument task = new TaskInstanceDocument();
        task.setId(id);
        task.setName("Install ONT");
        task.setTenantId("default");
        task.setOrderId("wo-1");
        task.setAssignedTechnicianId("tech-1");
        task.setStatus("in_progress");
        task.setOperationalPhase("manual_audit_pending");
        task.setUpdatedAt(Instant.now());
        Map<String, Object> output = new HashMap<>();
        output.put(
                "evidence_audit",
                Map.of("decision", "LOW_CONFIDENCE", "confidence_score", 42, "message", "review"));
        task.setOutputData(output);
        return task;
    }
}
