package com.wfm.integrated.integration.testresult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.wfm.integrated.integration.testresult.TestResultMappingProperties.Mapping;
import com.wfm.integrated.integration.testresult.domain.ExternalTestResultDocument;
import com.wfm.integrated.integration.testresult.domain.ExternalTestResultEventDocument;
import com.wfm.integrated.integration.testresult.repository.ExternalTestResultEventRepository;
import com.wfm.integrated.integration.testresult.repository.ExternalTestResultRepository;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

@ExtendWith(MockitoExtension.class)
class PendingExternalResultAttacherTest {

    private static final Instant NOW = Instant.parse("2026-12-17T15:00:00Z");
    private static final String ORDER_ID = "aaaaaaaaaaaaaaaaaaaaaaaa";
    private static final String TASK_ID = "bbbbbbbbbbbbbbbbbbbbbbbb";
    private static final String TASK_DEFINITION = "fiber_acceptance_test";

    @Mock
    private ExternalTestResultRepository resultRepository;

    @Mock
    private ExternalTestResultEventRepository eventRepository;

    @Mock
    private ExternalTestResultEvidenceService evidenceService;

    private PendingExternalResultAttacher attacher;

    @BeforeEach
    void setUp() {
        attacher = new PendingExternalResultAttacher(
                resultRepository,
                eventRepository,
                new TestResultMappingProperties(List.of(new Mapping("OTDR", TASK_DEFINITION, "otdr")), null),
                new TransactionTemplate(mock(PlatformTransactionManager.class)),
                Clock.fixed(NOW, ZoneOffset.UTC),
                evidenceService);
    }

    @AfterEach
    void clearSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    private static TaskInstanceDocument task(String taskDefinitionId, String status) {
        TaskInstanceDocument task = new TaskInstanceDocument();
        task.setId(TASK_ID);
        task.setOrderId(ORDER_ID);
        task.setTaskDefinitionId(taskDefinitionId);
        task.setStatus(status);
        return task;
    }

    private static ExternalTestResultDocument pending(String id) {
        ExternalTestResultDocument result = new ExternalTestResultDocument();
        result.setId(id);
        result.setSourceSystem("EXFO-TestCloud");
        result.setExternalResultId("R-" + id);
        result.setWorkOrderId(ORDER_ID);
        result.setTestType("OTDR");
        result.setTaskDefinitionId(TASK_DEFINITION);
        result.setEvidenceSlot("otdr");
        result.setLinkStatus("pending_task");
        return result;
    }

    private void givenPending(ExternalTestResultDocument... results) {
        when(resultRepository.findByWorkOrderIdAndLinkStatusOrderByMeasuredAtAsc(ORDER_ID, "pending_task"))
                .thenReturn(List.of(results));
    }

    @Test
    void attach_openTask_linksPendingResultsAndRecordsAuditEvents() {
        givenPending(pending("r1"), pending("r2"));
        when(resultRepository.attachPendingToTask(anyString(), eq(TASK_ID), eq(TASK_DEFINITION), eq("linked"), eq(NOW)))
                .thenReturn(1);

        List<String> attached = attacher.attach(task(TASK_DEFINITION, "pending"));

        assertThat(attached).containsExactly("r1", "r2");
        ArgumentCaptor<ExternalTestResultEventDocument> events =
                ArgumentCaptor.forClass(ExternalTestResultEventDocument.class);
        verify(eventRepository, times(2)).save(events.capture());
        assertThat(events.getAllValues()).allSatisfy(event -> {
            assertThat(event.getEventType()).isEqualTo(ExternalTestResultEventDocument.EVENT_TASK_ATTACHED);
            assertThat(event.getLinkStatus()).isEqualTo("linked");
            assertThat(event.getDetails())
                    .containsEntry("previousLinkStatus", "pending_task")
                    .containsEntry("taskId", TASK_ID)
                    .containsEntry("taskDefinitionId", TASK_DEFINITION)
                    .containsEntry("evidenceSlot", "otdr");
        });
    }

    @Test
    void attach_closedTask_marksResultsLate() {
        givenPending(pending("r1"));
        when(resultRepository.attachPendingToTask("r1", TASK_ID, TASK_DEFINITION, "late", NOW)).thenReturn(1);

        assertThat(attacher.attach(task(TASK_DEFINITION, "completed"))).containsExactly("r1");

        ArgumentCaptor<ExternalTestResultEventDocument> event =
                ArgumentCaptor.forClass(ExternalTestResultEventDocument.class);
        verify(eventRepository).save(event.capture());
        assertThat(event.getValue().getLinkStatus()).isEqualTo("late");
    }

    @Test
    void attach_resultAlreadyLinkedConcurrently_isSkippedWithoutEvent() {
        givenPending(pending("r1"));
        when(resultRepository.attachPendingToTask("r1", TASK_ID, TASK_DEFINITION, "linked", NOW)).thenReturn(0);

        assertThat(attacher.attach(task(TASK_DEFINITION, "pending"))).isEmpty();
        verify(eventRepository, never()).save(any());
        verifyNoInteractions(evidenceService);
    }

    @Test
    void attach_recordsEachAttachedResultInEvidence() {
        givenPending(pending("r1"), pending("r2"));
        when(resultRepository.attachPendingToTask(anyString(), eq(TASK_ID), eq(TASK_DEFINITION), eq("linked"), eq(NOW)))
                .thenReturn(1);

        attacher.attach(task(TASK_DEFINITION, "pending"));

        verify(evidenceService).attach("r1");
        verify(evidenceService).attach("r2");
    }

    @Test
    void attach_taskOfAnyDefinition_linksPendingResults() {
        givenPending(pending("r1"));
        when(resultRepository.attachPendingToTask("r1", TASK_ID, "install_ont", "linked", NOW)).thenReturn(1);

        assertThat(attacher.attach(task("install_ont", "pending"))).containsExactly("r1");
    }

    @Test
    void attach_taskWithoutWorkOrder_doesNothing() {
        TaskInstanceDocument task = task(TASK_DEFINITION, "pending");
        task.setOrderId(null);

        assertThat(attacher.attach(task)).isEmpty();
        verifyNoInteractions(resultRepository, eventRepository);
    }

    @Test
    void onTaskCreated_insideTransaction_defersUntilAfterCommit() {
        givenPending(pending("r1"));
        when(resultRepository.attachPendingToTask("r1", TASK_ID, TASK_DEFINITION, "linked", NOW)).thenReturn(1);
        TransactionSynchronizationManager.initSynchronization();

        attacher.onTaskCreated(task(TASK_DEFINITION, "pending"));

        verifyNoInteractions(resultRepository);
        List<TransactionSynchronization> synchronizations = TransactionSynchronizationManager.getSynchronizations();
        assertThat(synchronizations).hasSize(1);
        synchronizations.getFirst().afterCommit();
        verify(resultRepository).attachPendingToTask("r1", TASK_ID, TASK_DEFINITION, "linked", NOW);
    }

    @Test
    void onTaskCreated_withoutTransaction_attachesImmediatelyAndSwallowsFailures() {
        when(resultRepository.findByWorkOrderIdAndLinkStatusOrderByMeasuredAtAsc(ORDER_ID, "pending_task"))
                .thenThrow(new IllegalStateException("db down"));

        attacher.onTaskCreated(task(TASK_DEFINITION, "pending"));

        verify(eventRepository, never()).save(any());
    }
}
