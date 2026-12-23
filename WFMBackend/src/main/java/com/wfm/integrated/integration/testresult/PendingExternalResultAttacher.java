package com.wfm.integrated.integration.testresult;

import com.wfm.integrated.common.logging.RequestCorrelationFilter;
import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.integration.testresult.domain.ExternalTestResultDocument;
import com.wfm.integrated.integration.testresult.domain.ExternalTestResultEventDocument;
import com.wfm.integrated.integration.testresult.dto.TestResultDtos.LinkStatus;
import com.wfm.integrated.integration.testresult.repository.ExternalTestResultEventRepository;
import com.wfm.integrated.integration.testresult.repository.ExternalTestResultRepository;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Links {@code pending_task} test results to a task once a task exists on
 * the work order. Results become {@code linked}, or {@code late} when the task is already closed,
 * and are then recorded in the task's evidence. After a successful link to an open task, the BPMN
 * acceptance workflow is signaled when that process is waiting for {@code externalTestResultReceived}.
 */
@Component
public class PendingExternalResultAttacher {

    private static final Logger log = LoggerFactory.getLogger(PendingExternalResultAttacher.class);

    private final ExternalTestResultRepository resultRepository;
    private final ExternalTestResultEventRepository eventRepository;
    private final TestResultMappingProperties mappings;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;
    private final ExternalTestResultEvidenceService evidenceService;
    private ExternalTestResultBpmnSignalService bpmnSignalService;

    @Autowired
    public PendingExternalResultAttacher(
            ExternalTestResultRepository resultRepository,
            ExternalTestResultEventRepository eventRepository,
            TestResultMappingProperties mappings,
            PlatformTransactionManager transactionManager,
            ExternalTestResultEvidenceService evidenceService) {
        this(
                resultRepository,
                eventRepository,
                mappings,
                requiresNew(transactionManager),
                Clock.systemUTC(),
                evidenceService);
    }

    PendingExternalResultAttacher(
            ExternalTestResultRepository resultRepository,
            ExternalTestResultEventRepository eventRepository,
            TestResultMappingProperties mappings,
            TransactionTemplate transactionTemplate,
            Clock clock,
            ExternalTestResultEvidenceService evidenceService) {
        this.resultRepository = resultRepository;
        this.eventRepository = eventRepository;
        this.mappings = mappings;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
        this.evidenceService = evidenceService;
    }

    /**
     * Task-creation hook. Inside a transaction the attachment runs after commit, so the task row is
     * visible to the foreign key and a failure here can never roll back task creation.
     */
    public void onTaskCreated(TaskInstanceDocument task) {
        if (!isAttachable(task)) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    attachSafely(task);
                }
            });
        } else {
            attachSafely(task);
        }
    }

    /**
     * Attaches the work order's pending results for this task's definition and records them in the
     * task's evidence; returns the attached result ids. Evidence failures are recorded on each result.
     */
    public List<String> attach(TaskInstanceDocument task) {
        if (!isAttachable(task)) {
            return List.of();
        }
        List<String> attached = transactionTemplate.execute(status -> attachInTransaction(task));
        if (attached == null) {
            return List.of();
        }
        attached.forEach(evidenceService::attach);
        if (bpmnSignalService != null && !mappings.isClosed(task.getStatus())) {
            attached.forEach(bpmnSignalService::signalIfReady);
        }
        return attached;
    }

    @Autowired(required = false)
    @Lazy
    void setBpmnSignalService(ExternalTestResultBpmnSignalService bpmnSignalService) {
        this.bpmnSignalService = bpmnSignalService;
    }

    private List<String> attachInTransaction(TaskInstanceDocument task) {
        List<ExternalTestResultDocument> pending =
                resultRepository.findByWorkOrderIdAndLinkStatusOrderByMeasuredAtAsc(
                        task.getOrderId(), LinkStatus.PENDING_TASK.value());
        if (pending.isEmpty()) {
            return List.of();
        }
        LinkStatus linkStatus = mappings.isClosed(task.getStatus()) ? LinkStatus.LATE : LinkStatus.LINKED;
        Instant now = clock.instant();
        String correlation = MDC.get(RequestCorrelationFilter.MDC_KEY);
        if (correlation != null && correlation.length() > ExternalTestResultService.MAX_CORRELATION_ID_LENGTH) {
            correlation = correlation.substring(0, ExternalTestResultService.MAX_CORRELATION_ID_LENGTH);
        }
        List<String> attached = new ArrayList<>();
        for (ExternalTestResultDocument result : pending) {
            if (resultRepository.attachPendingToTask(
                            result.getId(), task.getId(), task.getTaskDefinitionId(), linkStatus.value(), now)
                    == 0) {
                continue;
            }
            result.setTaskId(task.getId());
            result.setTaskDefinitionId(task.getTaskDefinitionId());
            result.setLinkStatus(linkStatus.value());
            eventRepository.save(attachedEvent(result, task, linkStatus, correlation, now));
            attached.add(result.getId());
            log.info(
                    "Attached pending test result resultId={} source={} externalResultId={} testType={} workOrderId={}"
                            + " taskId={} taskDefinitionId={} evidenceSlot={} linkStatus={}",
                    result.getId(),
                    result.getSourceSystem(),
                    result.getExternalResultId(),
                    result.getTestType(),
                    result.getWorkOrderId(),
                    task.getId(),
                    task.getTaskDefinitionId(),
                    result.getEvidenceSlot(),
                    linkStatus.value());
        }
        return attached;
    }

    private void attachSafely(TaskInstanceDocument task) {
        try {
            attach(task);
        } catch (RuntimeException ex) {
            log.warn(
                    "Could not attach pending test results to taskId={} workOrderId={} taskDefinitionId={}: {}",
                    task.getId(),
                    task.getOrderId(),
                    task.getTaskDefinitionId(),
                    ex.getMessage(),
                    ex);
        }
    }

    private boolean isAttachable(TaskInstanceDocument task) {
        return task != null && task.getId() != null && task.getOrderId() != null;
    }

    private static ExternalTestResultEventDocument attachedEvent(
            ExternalTestResultDocument result,
            TaskInstanceDocument task,
            LinkStatus linkStatus,
            String correlation,
            Instant now) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("previousLinkStatus", LinkStatus.PENDING_TASK.value());
        details.put("taskId", task.getId());
        details.put("taskDefinitionId", task.getTaskDefinitionId());
        details.put("evidenceSlot", result.getEvidenceSlot());
        details.put("taskStatus", task.getStatus());
        ExternalTestResultEventDocument event = new ExternalTestResultEventDocument();
        event.setId(IdGenerator.newId());
        event.setTestResultId(result.getId());
        event.setEventType(ExternalTestResultEventDocument.EVENT_TASK_ATTACHED);
        event.setLinkStatus(linkStatus.value());
        event.setCorrelationId(correlation);
        event.setMessage(linkStatus == LinkStatus.LATE
                ? "Pending test result attached to task that is already closed"
                : "Pending test result attached to newly available task");
        event.setDetails(details);
        event.setCreatedAt(now);
        return event;
    }

    private static TransactionTemplate requiresNew(PlatformTransactionManager transactionManager) {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return template;
    }
}
