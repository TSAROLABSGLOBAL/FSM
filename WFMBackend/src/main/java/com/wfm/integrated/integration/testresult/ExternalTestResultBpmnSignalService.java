package com.wfm.integrated.integration.testresult;

import com.wfm.integrated.common.logging.RequestCorrelationFilter;
import com.wfm.integrated.common.util.IdGenerator;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

/**
 * Signals the BPMN acceptance workflow when an external test result is linked to an open task.
 * The acceptance user task is never completed here; {@link ProcessService#completeTask} remains
 * the completion path, including AI validation, manual audit, and closure-policy checks.
 */
@Service
public class ExternalTestResultBpmnSignalService {

    private static final Logger log = LoggerFactory.getLogger(ExternalTestResultBpmnSignalService.class);

    private final ExternalTestResultRepository resultRepository;
    private final ExternalTestResultEventRepository eventRepository;
    private final TaskInstanceRepository taskInstanceRepository;
    private final ProcessInstanceRepository processInstanceRepository;
    private final ProcessService processService;
    private final TestResultMappingProperties mappings;
    private final Clock clock;

    @Autowired
    public ExternalTestResultBpmnSignalService(
            ExternalTestResultRepository resultRepository,
            ExternalTestResultEventRepository eventRepository,
            TaskInstanceRepository taskInstanceRepository,
            ProcessInstanceRepository processInstanceRepository,
            @Lazy ProcessService processService,
            TestResultMappingProperties mappings) {
        this(
                resultRepository,
                eventRepository,
                taskInstanceRepository,
                processInstanceRepository,
                processService,
                mappings,
                Clock.systemUTC());
    }

    ExternalTestResultBpmnSignalService(
            ExternalTestResultRepository resultRepository,
            ExternalTestResultEventRepository eventRepository,
            TaskInstanceRepository taskInstanceRepository,
            ProcessInstanceRepository processInstanceRepository,
            ProcessService processService,
            TestResultMappingProperties mappings,
            Clock clock) {
        this.resultRepository = resultRepository;
        this.eventRepository = eventRepository;
        this.taskInstanceRepository = taskInstanceRepository;
        this.processInstanceRepository = processInstanceRepository;
        this.processService = processService;
        this.mappings = mappings;
        this.clock = clock;
    }

    /** Signal every linked, still-open result for a task that has not already succeeded. */
    public void signalReadyResultsForTask(String taskId) {
        if (taskId == null || taskId.isBlank()) {
            return;
        }
        List<ExternalTestResultDocument> results = resultRepository.findByTaskIdOrderByMeasuredAtDesc(taskId);
        for (int i = results.size() - 1; i >= 0; i--) {
            signalIfReady(results.get(i).getId());
        }
    }

    public void signalIfReady(String resultId) {
        if (resultId == null || resultId.isBlank()) {
            return;
        }
        ExternalTestResultDocument result = resultRepository.findById(resultId).orElse(null);
        if (result == null) {
            return;
        }
        if (alreadySignaled(result.getId())) {
            return;
        }
        if (!LinkStatus.LINKED.value().equals(result.getLinkStatus()) || result.getTaskId() == null) {
            return;
        }
        TaskInstanceDocument task = taskInstanceRepository.findById(result.getTaskId()).orElse(null);
        if (task == null) {
            return;
        }
        if (mappings.isClosed(task.getStatus())) {
            record(
                    result,
                    ExternalTestResultEventDocument.EVENT_BPMN_SIGNAL_SKIPPED,
                    "BPMN signal skipped because the linked task is closed",
                    Map.of("taskId", task.getId(), "taskStatus", String.valueOf(task.getStatus())));
            return;
        }
        ProcessInstanceDocument process = resolveProcess(task);
        if (process == null || !processService.isWaitingForExternalTestResult(process.getId())) {
            return;
        }

        boolean retry = eventRepository.countByTestResultIdAndEventType(
                        result.getId(), ExternalTestResultEventDocument.EVENT_BPMN_SIGNAL_FAILED)
                > 0;
        if (retry) {
            record(
                    result,
                    ExternalTestResultEventDocument.EVENT_BPMN_SIGNAL_RETRIED,
                    "Retrying BPMN message signal after a previous failure",
                    signalDetails(result, task, process, null));
        }
        record(
                result,
                ExternalTestResultEventDocument.EVENT_BPMN_SIGNAL_ATTEMPTED,
                "Attempting BPMN message signal externalTestResultReceived",
                signalDetails(result, task, process, null));
        try {
            Map<String, Object> variables = new LinkedHashMap<>();
            variables.put(ExternalTestResultBpmn.VAR_STATUS, result.getStatus());
            variables.put(ExternalTestResultBpmn.VAR_RESULT_ID, result.getExternalResultId());
            variables.put(ExternalTestResultBpmn.VAR_SLOT, result.getEvidenceSlot());
            processService.correlateExternalTestResult(process.getId(), task.getTenantId(), variables);
            record(
                    result,
                    ExternalTestResultEventDocument.EVENT_BPMN_SIGNAL_SUCCEEDED,
                    "BPMN message externalTestResultReceived signaled",
                    signalDetails(result, task, process, null));
            log.info(
                    "Signaled BPMN message {} resultId={} taskId={} processInstanceId={} status={}",
                    ExternalTestResultBpmn.MESSAGE_NAME,
                    result.getId(),
                    task.getId(),
                    process.getId(),
                    result.getStatus());
        } catch (RuntimeException ex) {
            record(
                    result,
                    ExternalTestResultEventDocument.EVENT_BPMN_SIGNAL_FAILED,
                    "BPMN message signal failed; result retained for retry",
                    signalDetails(result, task, process, ex.getMessage()));
            log.warn(
                    "BPMN signal failed resultId={} taskId={} processInstanceId={}: {}",
                    result.getId(),
                    task.getId(),
                    process.getId(),
                    ex.getMessage());
        }
    }

    private boolean alreadySignaled(String resultId) {
        return eventRepository.countByTestResultIdAndEventType(
                        resultId, ExternalTestResultEventDocument.EVENT_BPMN_SIGNAL_SUCCEEDED)
                > 0;
    }

    private ProcessInstanceDocument resolveProcess(TaskInstanceDocument task) {
        if (task.getProcessInstanceId() != null) {
            return processInstanceRepository.findById(task.getProcessInstanceId()).orElse(null);
        }
        if (task.getOrderId() == null) {
            return null;
        }
        String tenant = task.getTenantId() != null ? task.getTenantId() : "default";
        return processInstanceRepository.findByOrder(tenant, task.getOrderId()).stream()
                .filter(process -> processService.isWaitingForExternalTestResult(process.getId()))
                .findFirst()
                .orElse(null);
    }

    private Map<String, Object> signalDetails(
            ExternalTestResultDocument result,
            TaskInstanceDocument task,
            ProcessInstanceDocument process,
            String error) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("messageName", ExternalTestResultBpmn.MESSAGE_NAME);
        details.put("taskId", task.getId());
        details.put("processInstanceId", process.getId());
        details.put(ExternalTestResultBpmn.VAR_STATUS, result.getStatus());
        details.put(ExternalTestResultBpmn.VAR_RESULT_ID, result.getExternalResultId());
        details.put(ExternalTestResultBpmn.VAR_SLOT, result.getEvidenceSlot());
        if (error != null) {
            details.put("error", error);
        }
        return details;
    }

    private void record(
            ExternalTestResultDocument result, String eventType, String message, Map<String, Object> details) {
        Instant now = clock.instant();
        String correlation = result.getCorrelationId();
        if (correlation == null) {
            correlation = MDC.get(RequestCorrelationFilter.MDC_KEY);
        }
        ExternalTestResultEventDocument event = new ExternalTestResultEventDocument();
        event.setId(IdGenerator.newId());
        event.setTestResultId(result.getId());
        event.setEventType(eventType);
        event.setLinkStatus(result.getLinkStatus());
        event.setIdempotencyKey(result.getIdempotencyKey());
        event.setCorrelationId(correlation);
        event.setMessage(message);
        event.setDetails(details != null ? new LinkedHashMap<>(details) : new LinkedHashMap<>());
        event.setCreatedAt(now);
        eventRepository.save(event);
    }
}
