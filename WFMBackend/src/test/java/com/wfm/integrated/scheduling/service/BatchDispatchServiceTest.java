package com.wfm.integrated.scheduling.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.wfm.integrated.agent.service.AiDecisionLogService;
import com.wfm.integrated.integration.vendor.VendorServiceClient;
import com.wfm.integrated.notification.service.NotificationService;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class BatchDispatchServiceTest {

    @Mock ConstraintBasedDispatcher dispatcher;
    @Mock TaskInstanceRepository taskRepository;
    @Mock VendorServiceClient vendorServiceClient;
    @Mock AiDecisionLogService decisionLogService;
    @Mock NotificationService notificationService;
    @Mock SlaDeadlineService slaDeadlineService;
    @Mock com.wfm.integrated.process.service.AssignmentAuditService assignmentAuditService;

    BatchDispatchService service;

    private static final DispatchCandidate GOOD_CANDIDATE =
            new DispatchCandidate("tech-1", "Tech One", 85.0, 0.85, 10, 0, 100.0, 70.0, "good", true, null);
    private static final DispatchCandidate BAD_CANDIDATE =
            new DispatchCandidate("tech-2", "Tech Two", 0, 0, 0, 0, 0, 0, null, false, "at_capacity");

    @BeforeEach
    void setUp() {
        lenient().when(slaDeadlineService.computeDeadline(any(), any()))
                .thenAnswer(inv -> ((Instant) inv.getArgument(1)).plusSeconds(24 * 3600L));
        lenient().when(taskRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        service = new BatchDispatchService(
                dispatcher,
                taskRepository,
                vendorServiceClient,
                decisionLogService,
                notificationService,
                slaDeadlineService,
                assignmentAuditService);
    }

    @Test
    void optimize_dryRun_neverCallsAssign() {
        when(taskRepository.findUnassigned("t1")).thenReturn(List.of(makeTask("task-a", "medium")));
        when(dispatcher.rankCandidates(any())).thenReturn(List.of(GOOD_CANDIDATE));

        var result = service.optimize(null, true, "t1");

        verify(vendorServiceClient, never()).assignTask(anyString(), anyString());
        assertThat(result.assignments()).hasSize(1);
        assertThat(result.assignments().get(0).dryRun()).isTrue();
        assertThat(result.unassignableTaskIds()).isEmpty();
    }

    @Test
    void optimize_execute_callsAssignAndSavesTask() {
        TaskInstanceDocument task = makeTask("task-a", "medium");
        when(taskRepository.findUnassigned("t1")).thenReturn(List.of(task));
        when(dispatcher.rankCandidates(any())).thenReturn(List.of(GOOD_CANDIDATE));
        when(vendorServiceClient.assignTask("task-a", "tech-1")).thenReturn(true);
        when(taskRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var result = service.optimize(null, false, "t1");

        verify(vendorServiceClient).assignTask("task-a", "tech-1");
        verify(taskRepository, org.mockito.Mockito.atLeastOnce()).save(task);
        assertThat(task.getAssignedTechnicianId()).isEqualTo("tech-1");
        assertThat(task.getAssignmentScore()).isEqualTo(85.0);
        assertThat(result.assignments()).hasSize(1);
        assertThat(result.assignments().get(0).dryRun()).isFalse();
    }

    @Test
    void optimize_prioritySorting_criticalBeforeLow() {
        TaskInstanceDocument low = makeTask("low-task", "low");
        TaskInstanceDocument critical = makeTask("critical-task", "critical");
        when(taskRepository.findUnassigned("t1")).thenReturn(List.of(low, critical));
        // First call for critical returns good candidate; second for low also returns good
        when(dispatcher.rankCandidates(any())).thenReturn(List.of(GOOD_CANDIDATE));

        var result = service.optimize(null, true, "t1");

        assertThat(result.assignments()).hasSize(2);
        // critical task should be first in assignments list
        assertThat(result.assignments().get(0).taskId()).isEqualTo("critical-task");
    }

    @Test
    void optimize_noPassingCandidates_taskIsUnassignable() {
        when(taskRepository.findUnassigned("t1")).thenReturn(List.of(makeTask("task-x", "medium")));
        when(dispatcher.rankCandidates(any())).thenReturn(List.of(BAD_CANDIDATE));

        var result = service.optimize(null, true, "t1");

        assertThat(result.assignments()).isEmpty();
        assertThat(result.unassignableTaskIds()).containsExactly("task-x");
    }

    @Test
    void optimize_nullTaskIds_queriesRepository() {
        when(taskRepository.findUnassigned("t1")).thenReturn(List.of());

        service.optimize(null, true, "t1");

        verify(taskRepository).findUnassigned("t1");
    }

    @Test
    void optimize_specificTaskIds_loadsById() {
        TaskInstanceDocument task = makeTask("task-z", "high");
        when(taskRepository.findById("task-z")).thenReturn(Optional.of(task));
        when(dispatcher.rankCandidates(any())).thenReturn(List.of(GOOD_CANDIDATE));

        var result = service.optimize(List.of("task-z"), true, "t1");

        verify(taskRepository, never()).findUnassigned(anyString());
        assertThat(result.assignments()).hasSize(1);
    }

    @Test
    void optimize_inMemoryConflictPrevention_secondTaskUnassignable() {
        // Two tasks with the same window; dispatcher is called with growing inMemoryBookings
        // First call returns good candidate; second call returns only rejected (simulating conflict)
        TaskInstanceDocument t1 = makeTask("t1", "high");
        t1.setScheduledStart(Instant.parse("2026-06-13T10:00:00Z"));
        t1.setScheduledEnd(Instant.parse("2026-06-13T11:00:00Z"));
        TaskInstanceDocument t2 = makeTask("t2", "high");
        t2.setScheduledStart(Instant.parse("2026-06-13T10:00:00Z"));
        t2.setScheduledEnd(Instant.parse("2026-06-13T11:00:00Z"));

        when(taskRepository.findUnassigned("ten")).thenReturn(List.of(t1, t2));
        when(dispatcher.rankCandidates(any()))
                .thenReturn(List.of(GOOD_CANDIDATE))       // first task gets assigned
                .thenReturn(List.of(BAD_CANDIDATE));       // second task: only bad candidate

        var result = service.optimize(null, true, "ten");

        assertThat(result.assignments()).hasSize(1);
        assertThat(result.unassignableTaskIds()).containsExactly("t2");
    }

    @Test
    void optimize_assignFailure_marksTaskUnassignable() {
        TaskInstanceDocument task = makeTask("task-fail", "medium");
        when(taskRepository.findUnassigned("t1")).thenReturn(List.of(task));
        when(dispatcher.rankCandidates(any())).thenReturn(List.of(GOOD_CANDIDATE));
        when(vendorServiceClient.assignTask("task-fail", "tech-1")).thenReturn(false);

        var result = service.optimize(null, false, "t1");

        assertThat(result.assignments()).isEmpty();
        assertThat(result.unassignableTaskIds()).containsExactly("task-fail");
        verify(notificationService, never()).notifyTaskAssigned(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void optimize_returnsOptimizerVersion() {
        when(taskRepository.findUnassigned("t1")).thenReturn(List.of());

        var result = service.optimize(null, true, "t1");

        assertThat(result.optimizerVersion()).isEqualTo("v1.0");
        assertThat(result.planId()).isNotBlank();
    }

    private TaskInstanceDocument makeTask(String id, String priority) {
        TaskInstanceDocument t = new TaskInstanceDocument();
        t.setId(id);
        t.setName("Task " + id);
        t.setTenantId("t1");
        t.setPriority(priority);
        t.setEstimatedDurationMinutes(60);
        return t;
    }
}
