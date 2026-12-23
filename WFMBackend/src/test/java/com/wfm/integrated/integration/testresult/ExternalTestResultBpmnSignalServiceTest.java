package com.wfm.integrated.integration.testresult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.wfm.integrated.bpmn.dto.BpmnAdvanceResponse;
import com.wfm.integrated.common.exception.DownstreamServiceException;
import com.wfm.integrated.integration.testresult.TestResultMappingProperties.Mapping;
import com.wfm.integrated.integration.testresult.domain.ExternalTestResultDocument;
import com.wfm.integrated.integration.testresult.domain.ExternalTestResultEventDocument;
import com.wfm.integrated.integration.testresult.dto.TestResultDtos.LinkStatus;
import com.wfm.integrated.integration.testresult.repository.ExternalTestResultEventRepository;
import com.wfm.integrated.integration.testresult.repository.ExternalTestResultRepository;
import com.wfm.integrated.process.domain.ProcessInstanceDocument;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.repository.ProcessInstanceRepository;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import com.wfm.integrated.process.service.ProcessService;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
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
class ExternalTestResultBpmnSignalServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-19T15:00:00Z");
    private static final String RESULT_ID = "result-1";
    private static final String TASK_ID = "task-1";
    private static final String PROCESS_ID = "proc-1";

    @Mock private ExternalTestResultRepository resultRepository;
    @Mock private ExternalTestResultEventRepository eventRepository;
    @Mock private TaskInstanceRepository taskInstanceRepository;
    @Mock private ProcessInstanceRepository processInstanceRepository;
    @Mock private ProcessService processService;

    private ExternalTestResultBpmnSignalService service;

    @BeforeEach
    void setUp() {
        service = new ExternalTestResultBpmnSignalService(
                resultRepository,
                eventRepository,
                taskInstanceRepository,
                processInstanceRepository,
                processService,
                new TestResultMappingProperties(
                        List.of(new Mapping("OTDR", "fiber_acceptance_test", "otdr")), null),
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void passedResult_signalsBpmnWithProcessVariables() {
        givenLinkedOpenWaiting("passed");
        when(processService.correlateExternalTestResult(eq(PROCESS_ID), eq("default"), any()))
                .thenReturn(new BpmnAdvanceResponse("e1", List.of(), Map.of(), false));

        service.signalIfReady(RESULT_ID);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> vars = ArgumentCaptor.forClass(Map.class);
        verify(processService).correlateExternalTestResult(eq(PROCESS_ID), eq("default"), vars.capture());
        assertThat(vars.getValue())
                .containsEntry(ExternalTestResultBpmn.VAR_STATUS, "passed")
                .containsEntry(ExternalTestResultBpmn.VAR_RESULT_ID, "OTDR-1")
                .containsEntry(ExternalTestResultBpmn.VAR_SLOT, "otdr");
        assertThat(savedEventTypes())
                .containsExactly(
                        ExternalTestResultEventDocument.EVENT_BPMN_SIGNAL_ATTEMPTED,
                        ExternalTestResultEventDocument.EVENT_BPMN_SIGNAL_SUCCEEDED);
    }

    @Test
    void failedAndErrorResults_areSignaledWithTheirStatus() {
        givenLinkedOpenWaiting("failed");
        when(processService.correlateExternalTestResult(eq(PROCESS_ID), eq("default"), any()))
                .thenReturn(BpmnAdvanceResponse.empty());
        service.signalIfReady(RESULT_ID);
        verify(processService).correlateExternalTestResult(eq(PROCESS_ID), eq("default"), any());

        givenLinkedOpenWaiting("error");
        service.signalIfReady(RESULT_ID);
        verify(processService, times(2)).correlateExternalTestResult(eq(PROCESS_ID), eq("default"), any());
    }

    @Test
    void pendingResult_doesNotSignal() {
        ExternalTestResultDocument result = result("passed", LinkStatus.PENDING_TASK, null);
        when(resultRepository.findById(RESULT_ID)).thenReturn(Optional.of(result));
        when(eventRepository.countByTestResultIdAndEventType(
                        RESULT_ID, ExternalTestResultEventDocument.EVENT_BPMN_SIGNAL_SUCCEEDED))
                .thenReturn(0L);

        service.signalIfReady(RESULT_ID);

        verify(processService, never()).correlateExternalTestResult(anyString(), anyString(), any());
    }

    @Test
    void closedTask_skipsSignalAndAudits() {
        ExternalTestResultDocument result = result("passed", LinkStatus.LINKED, TASK_ID);
        TaskInstanceDocument task = task("completed");
        when(resultRepository.findById(RESULT_ID)).thenReturn(Optional.of(result));
        when(eventRepository.countByTestResultIdAndEventType(
                        RESULT_ID, ExternalTestResultEventDocument.EVENT_BPMN_SIGNAL_SUCCEEDED))
                .thenReturn(0L);
        when(taskInstanceRepository.findById(TASK_ID)).thenReturn(Optional.of(task));

        service.signalIfReady(RESULT_ID);

        verify(processService, never()).correlateExternalTestResult(anyString(), anyString(), any());
        assertThat(savedEventTypes()).containsExactly(ExternalTestResultEventDocument.EVENT_BPMN_SIGNAL_SKIPPED);
    }

    @Test
    void duplicateSuccessfulSignal_isNotRepeated() {
        when(resultRepository.findById(RESULT_ID)).thenReturn(Optional.of(result("passed", LinkStatus.LINKED, TASK_ID)));
        when(eventRepository.countByTestResultIdAndEventType(
                        RESULT_ID, ExternalTestResultEventDocument.EVENT_BPMN_SIGNAL_SUCCEEDED))
                .thenReturn(1L);

        service.signalIfReady(RESULT_ID);

        verify(processService, never()).correlateExternalTestResult(anyString(), anyString(), any());
        verify(eventRepository, never()).save(any());
    }

    @Test
    void engineFailure_keepsResultAndRecordsRetryableFailure() {
        givenLinkedOpenWaiting("passed");
        when(processService.correlateExternalTestResult(eq(PROCESS_ID), eq("default"), any()))
                .thenThrow(new DownstreamServiceException("engine down", 502));

        service.signalIfReady(RESULT_ID);

        assertThat(savedEventTypes())
                .containsExactly(
                        ExternalTestResultEventDocument.EVENT_BPMN_SIGNAL_ATTEMPTED,
                        ExternalTestResultEventDocument.EVENT_BPMN_SIGNAL_FAILED);
        verify(resultRepository, never()).delete(any());
    }

    @Test
    void retryAfterFailure_recordsRetryThenSuccess() {
        givenLinkedOpenWaiting("passed");
        when(eventRepository.countByTestResultIdAndEventType(
                        RESULT_ID, ExternalTestResultEventDocument.EVENT_BPMN_SIGNAL_FAILED))
                .thenReturn(1L);
        when(processService.correlateExternalTestResult(eq(PROCESS_ID), eq("default"), any()))
                .thenReturn(BpmnAdvanceResponse.empty());

        service.signalIfReady(RESULT_ID);

        assertThat(savedEventTypes())
                .containsExactly(
                        ExternalTestResultEventDocument.EVENT_BPMN_SIGNAL_RETRIED,
                        ExternalTestResultEventDocument.EVENT_BPMN_SIGNAL_ATTEMPTED,
                        ExternalTestResultEventDocument.EVENT_BPMN_SIGNAL_SUCCEEDED);
    }

    private void givenLinkedOpenWaiting(String status) {
        ExternalTestResultDocument result = result(status, LinkStatus.LINKED, TASK_ID);
        TaskInstanceDocument task = task("assigned");
        ProcessInstanceDocument process = new ProcessInstanceDocument();
        process.setId(PROCESS_ID);
        process.setTenantId("default");
        when(resultRepository.findById(RESULT_ID)).thenReturn(Optional.of(result));
        when(eventRepository.countByTestResultIdAndEventType(
                        RESULT_ID, ExternalTestResultEventDocument.EVENT_BPMN_SIGNAL_SUCCEEDED))
                .thenReturn(0L);
        when(taskInstanceRepository.findById(TASK_ID)).thenReturn(Optional.of(task));
        when(processInstanceRepository.findById(PROCESS_ID)).thenReturn(Optional.of(process));
        when(processService.isWaitingForExternalTestResult(PROCESS_ID)).thenReturn(true);
    }

    private static ExternalTestResultDocument result(String status, LinkStatus linkStatus, String taskId) {
        ExternalTestResultDocument result = new ExternalTestResultDocument();
        result.setId(RESULT_ID);
        result.setExternalResultId("OTDR-1");
        result.setStatus(status);
        result.setLinkStatus(linkStatus.value());
        result.setTaskId(taskId);
        result.setEvidenceSlot("otdr");
        return result;
    }

    private static TaskInstanceDocument task(String status) {
        TaskInstanceDocument task = new TaskInstanceDocument();
        task.setId(TASK_ID);
        task.setTenantId("default");
        task.setProcessInstanceId(PROCESS_ID);
        task.setStatus(status);
        task.setTaskDefinitionId("fiber_acceptance_test");
        return task;
    }

    private List<String> savedEventTypes() {
        ArgumentCaptor<ExternalTestResultEventDocument> captor =
                ArgumentCaptor.forClass(ExternalTestResultEventDocument.class);
        verify(eventRepository, org.mockito.Mockito.atLeastOnce()).save(captor.capture());
        return captor.getAllValues().stream().map(ExternalTestResultEventDocument::getEventType).toList();
    }
}
