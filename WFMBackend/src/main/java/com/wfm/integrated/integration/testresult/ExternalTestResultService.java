package com.wfm.integrated.integration.testresult;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.integration.testresult.domain.ExternalTestResultDocument;
import com.wfm.integrated.integration.testresult.domain.ExternalTestResultEventDocument;
import com.wfm.integrated.integration.testresult.dto.TestResultDtos.LinkStatus;
import com.wfm.integrated.integration.testresult.dto.TestResultDtos.TestDevice;
import com.wfm.integrated.integration.testresult.dto.TestResultDtos.TestDocument;
import com.wfm.integrated.integration.testresult.dto.TestResultDtos.TestMeasurement;
import com.wfm.integrated.integration.testresult.dto.TestResultDtos.TestResultAcknowledgement;
import com.wfm.integrated.integration.testresult.dto.TestResultDtos.TestResultEvent;
import com.wfm.integrated.integration.testresult.dto.TestResultDtos.TestResultResponse;
import com.wfm.integrated.integration.testresult.dto.TestResultDtos.TestResultSubmissionRequest;
import com.wfm.integrated.integration.testresult.repository.ExternalTestResultEventRepository;
import com.wfm.integrated.integration.testresult.repository.ExternalTestResultRepository;
import com.wfm.integrated.order.domain.OrderDocument;
import com.wfm.integrated.order.repository.OrderRepository;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Persists results from external test systems and serves them back. A result is identified by
 * {@code sourceSystem + externalResultId}; resubmissions return the original result as
 * {@code duplicate} and are recorded as events, never as new results. An {@code Idempotency-Key}
 * header is bound to the first result it was used with. Once stored, a result with a task is
 * recorded in that task's evidence; a resubmission retries this if it has not succeeded yet.
 */
@Service
public class ExternalTestResultService {

    private static final Logger log = LoggerFactory.getLogger(ExternalTestResultService.class);

    static final Duration MAX_CLOCK_SKEW = Duration.ofMinutes(5);
    static final int MAX_IDEMPOTENCY_KEY_LENGTH = 255;
    static final int MAX_CORRELATION_ID_LENGTH = 128;

    static final String RESOLUTION_EXPLICIT = "explicit_task";
    static final String RESOLUTION_MAPPED = "order_task";
    static final String RESOLUTION_NONE = "no_task";

    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};
    private static final TypeReference<List<TestMeasurement>> MEASUREMENTS_TYPE = new TypeReference<>() {};

    private final ExternalTestResultRepository resultRepository;
    private final ExternalTestResultEventRepository eventRepository;
    private final OrderRepository orderRepository;
    private final TaskInstanceRepository taskInstanceRepository;
    private final TransactionTemplate transactionTemplate;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final Duration lateThreshold;
    private final TestResultMappingProperties mappings;
    private final ExternalTestResultEvidenceService evidenceService;
    private ExternalTestResultBpmnSignalService bpmnSignalService;

    @Autowired
    public ExternalTestResultService(
            ExternalTestResultRepository resultRepository,
            ExternalTestResultEventRepository eventRepository,
            OrderRepository orderRepository,
            TaskInstanceRepository taskInstanceRepository,
            PlatformTransactionManager transactionManager,
            ObjectMapper objectMapper,
            @Value("${wfm.integration.test-results.late-threshold:PT72H}") Duration lateThreshold,
            TestResultMappingProperties mappings,
            ExternalTestResultEvidenceService evidenceService) {
        this(
                resultRepository,
                eventRepository,
                orderRepository,
                taskInstanceRepository,
                new TransactionTemplate(transactionManager),
                objectMapper,
                Clock.systemUTC(),
                lateThreshold,
                mappings,
                evidenceService);
    }

    ExternalTestResultService(
            ExternalTestResultRepository resultRepository,
            ExternalTestResultEventRepository eventRepository,
            OrderRepository orderRepository,
            TaskInstanceRepository taskInstanceRepository,
            TransactionTemplate transactionTemplate,
            ObjectMapper objectMapper,
            Clock clock,
            Duration lateThreshold,
            TestResultMappingProperties mappings,
            ExternalTestResultEvidenceService evidenceService) {
        this.resultRepository = resultRepository;
        this.eventRepository = eventRepository;
        this.orderRepository = orderRepository;
        this.taskInstanceRepository = taskInstanceRepository;
        this.transactionTemplate = transactionTemplate;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.lateThreshold = lateThreshold;
        this.mappings = mappings;
        this.evidenceService = evidenceService;
    }

    public TestResultAcknowledgement submit(
            TestResultSubmissionRequest request, String idempotencyKey, String correlationId) {
        Instant now = clock.instant();
        String headerKey = blankToNull(idempotencyKey);
        String correlation = truncate(blankToNull(correlationId), MAX_CORRELATION_ID_LENGTH);
        Instant measuredAt = request.measuredAt().toInstant().truncatedTo(ChronoUnit.MICROS);
        validate(headerKey, measuredAt, now);
        String testType = request.testType().trim();
        String evidenceSlot = evidenceSlotFor(testType);

        String sourceSystem = request.sourceSystem().trim();
        String externalResultId = request.externalResultId().trim();
        String effectiveKey = headerKey != null ? headerKey : sourceSystem + ":" + externalResultId;

        Optional<ExternalTestResultDocument> previous = findPrevious(sourceSystem, externalResultId, headerKey);
        if (previous.isPresent()) {
            return recordDuplicate(previous.get(), request, testType, measuredAt, headerKey, effectiveKey, correlation, now);
        }

        OrderDocument order = resolveOrder(request);
        TaskResolution resolution = resolveTask(blankToNull(request.taskId()), order);
        TaskInstanceDocument task = resolution.task();
        LinkStatus linkStatus = classify(task, measuredAt, now);
        String taskDefinitionId = task != null ? task.getTaskDefinitionId() : null;

        ExternalTestResultDocument result = new ExternalTestResultDocument();
        result.setId(IdGenerator.newId());
        result.setExternalResultId(externalResultId);
        result.setSourceSystem(sourceSystem);
        result.setWorkOrderId(order.getId());
        result.setExternalOrderId(Objects.requireNonNullElse(blankToNull(request.externalOrderId()), order.getExternalId()));
        result.setTaskId(task != null ? task.getId() : null);
        result.setTestType(testType);
        result.setTaskDefinitionId(taskDefinitionId);
        result.setEvidenceSlot(evidenceSlot);
        result.setStatus(request.status());
        result.setLinkStatus(linkStatus.value());
        result.setMeasuredAt(measuredAt);
        result.setReceivedAt(now);
        result.setResultPayload(payloadOf(request));
        result.setIdempotencyKey(headerKey);
        result.setCorrelationId(correlation);
        result.setCreatedAt(now);
        result.setUpdatedAt(now);

        ExternalTestResultEventDocument received = event(
                result.getId(), ExternalTestResultEventDocument.EVENT_RECEIVED, linkStatus, headerKey, correlation, now);
        received.setDetails(resolutionDetails(testType, evidenceSlot, taskDefinitionId, resolution, linkStatus));
        try {
            transactionTemplate.executeWithoutResult(status -> {
                resultRepository.saveAndFlush(result);
                eventRepository.save(received);
            });
        } catch (DataIntegrityViolationException race) {
            ExternalTestResultDocument winner =
                    findPrevious(sourceSystem, externalResultId, headerKey).orElseThrow(() -> race);
            return recordDuplicate(winner, request, testType, measuredAt, headerKey, effectiveKey, correlation, now);
        }

        log.info(
                "Accepted test result source={} externalResultId={} testType={} status={} linkStatus={} resultId={}"
                        + " workOrderId={} taskDefinitionId={} evidenceSlot={} taskId={} resolution={}",
                sourceSystem,
                externalResultId,
                testType,
                request.status(),
                linkStatus.value(),
                result.getId(),
                result.getWorkOrderId(),
                result.getTaskDefinitionId(),
                result.getEvidenceSlot(),
                result.getTaskId(),
                resolution.method());
        String evidenceStatus =
                result.getTaskId() != null ? evidenceService.attach(result.getId()) : result.getEvidenceStatus();
        signalBpmnIfLinked(result.getId(), linkStatus);
        return acknowledgement(result, linkStatus, correlation, effectiveKey, evidenceStatus);
    }

    public TestResultResponse get(String resultId) {
        ExternalTestResultDocument result = resultRepository
                .findById(resultId)
                .orElseThrow(() -> new ResourceNotFoundException("Test result not found: " + resultId));
        List<TestResultEvent> history = eventRepository.findByTestResultIdOrderByCreatedAtAsc(resultId).stream()
                .map(ExternalTestResultService::toEvent)
                .toList();
        return toResponse(result, history);
    }

    public List<TestResultResponse> listByWorkOrder(String workOrderId) {
        if (blankToNull(workOrderId) == null) {
            throw new TestResultValidationException(List.of("workOrderId: must not be blank"));
        }
        OrderDocument order = orderRepository
                .findById(workOrderId.trim())
                .orElseThrow(() -> new ResourceNotFoundException("Work order not found: " + workOrderId));
        return resultRepository.findByWorkOrderIdOrderByMeasuredAtDesc(order.getId()).stream()
                .map(result -> toResponse(result, null))
                .toList();
    }

    /** Results linked to the task, newest measurement first. History is omitted, as with work-order listing. */
    public List<TestResultResponse> listByTaskId(String taskId) {
        String id = requireTaskId(taskId);
        return resultRepository.findByTaskIdOrderByMeasuredAtDesc(id).stream()
                .map(result -> toResponse(result, null))
                .toList();
    }

    /**
     * Newest result linked to the task. Ordering matches {@link #listByTaskId}: latest {@code measuredAt},
     * then latest {@code receivedAt}. History is omitted.
     */
    public TestResultResponse latestByTaskId(String taskId) {
        String id = requireTaskId(taskId);
        ExternalTestResultDocument result = resultRepository
                .findFirstByTaskIdOrderByMeasuredAtDescReceivedAtDesc(id)
                .orElseThrow(() -> new ResourceNotFoundException("No test result found for task: " + id));
        return toResponse(result, null);
    }

    private String requireTaskId(String taskId) {
        String id = blankToNull(taskId);
        if (id == null) {
            throw new ResourceNotFoundException("Task not found: " + taskId);
        }
        taskInstanceRepository
                .findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Task not found: " + id));
        return id;
    }

    private void validate(String headerKey, Instant measuredAt, Instant now) {
        List<String> errors = new ArrayList<>();
        if (headerKey != null && headerKey.length() > MAX_IDEMPOTENCY_KEY_LENGTH) {
            errors.add("Idempotency-Key: must be at most %d characters".formatted(MAX_IDEMPOTENCY_KEY_LENGTH));
        }
        if (measuredAt.isAfter(now.plus(MAX_CLOCK_SKEW))) {
            errors.add("measuredAt: must not be in the future");
        }
        if (!errors.isEmpty()) {
            throw new TestResultValidationException(errors);
        }
    }

    private Optional<ExternalTestResultDocument> findPrevious(
            String sourceSystem, String externalResultId, String headerKey) {
        if (headerKey != null) {
            Optional<ExternalTestResultDocument> bound = resultRepository.findByIdempotencyKey(headerKey);
            if (bound.isPresent()) {
                ExternalTestResultDocument result = bound.get();
                if (!result.getSourceSystem().equals(sourceSystem)
                        || !result.getExternalResultId().equals(externalResultId)) {
                    throw new BusinessRuleViolationException(
                            "Idempotency-Key '%s' was already used for a different test result".formatted(headerKey));
                }
                return bound;
            }
        }
        return resultRepository.findBySourceSystemAndExternalResultId(sourceSystem, externalResultId);
    }

    private OrderDocument resolveOrder(TestResultSubmissionRequest request) {
        String workOrderId = blankToNull(request.workOrderId());
        String externalOrderId = blankToNull(request.externalOrderId());
        if (workOrderId == null) {
            return orderRepository
                    .findById(externalOrderId)
                    .orElseThrow(() -> new TestResultReferenceException(
                            "unknown-work-order", "No work order found for externalOrderId '%s'".formatted(externalOrderId)));
        }
        OrderDocument order = orderRepository
                .findById(workOrderId)
                .orElseThrow(() -> new TestResultReferenceException(
                        "unknown-work-order", "Work order '%s' not found".formatted(workOrderId)));
        if (externalOrderId != null && !externalOrderId.equals(order.getExternalId())) {
            throw new TestResultReferenceException(
                    "work-order-mismatch",
                    "externalOrderId '%s' does not belong to work order '%s'".formatted(externalOrderId, workOrderId));
        }
        return order;
    }

    /**
     * An explicit {@code taskId} must belong to the work order. Without one, the work order's tasks
     * are searched: the newest open task wins, otherwise the newest closed one (the result is then
     * late), otherwise none (pending). Test type is not required to match the task definition.
     */
    private TaskResolution resolveTask(String taskId, OrderDocument order) {
        if (taskId != null) {
            TaskInstanceDocument task = taskInstanceRepository
                    .findById(taskId)
                    .orElseThrow(() -> new TestResultReferenceException(
                            "unknown-task", "Task '%s' not found".formatted(taskId)));
            if (task.getOrderId() != null && !task.getOrderId().equals(order.getId())) {
                throw new TestResultReferenceException(
                        "task-order-mismatch",
                        "Task '%s' does not belong to work order '%s'".formatted(taskId, order.getId()));
            }
            return new TaskResolution(task, RESOLUTION_EXPLICIT);
        }
        List<TaskInstanceDocument> candidates = taskInstanceRepository.findByOrderId(order.getId());
        Comparator<TaskInstanceDocument> newestFirst = Comparator.comparing(
                        TaskInstanceDocument::getCreatedAt, Comparator.nullsLast(Comparator.naturalOrder()))
                .reversed();
        Optional<TaskInstanceDocument> open = candidates.stream()
                .filter(task -> !mappings.isClosed(task.getStatus()))
                .min(newestFirst);
        if (open.isPresent()) {
            return new TaskResolution(open.get(), RESOLUTION_MAPPED);
        }
        return candidates.stream()
                .min(newestFirst)
                .map(task -> new TaskResolution(task, RESOLUTION_MAPPED))
                .orElse(new TaskResolution(null, RESOLUTION_NONE));
    }

    private LinkStatus classify(TaskInstanceDocument task, Instant measuredAt, Instant now) {
        if (task != null && mappings.isClosed(task.getStatus())) {
            return LinkStatus.LATE;
        }
        if (measuredAt.isBefore(now.minus(lateThreshold))) {
            return LinkStatus.LATE;
        }
        return task != null ? LinkStatus.LINKED : LinkStatus.PENDING_TASK;
    }

    private Map<String, Object> resolutionDetails(
            String testType,
            String evidenceSlot,
            String taskDefinitionId,
            TaskResolution resolution,
            LinkStatus linkStatus) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("testType", testType);
        details.put("taskDefinitionId", taskDefinitionId);
        details.put("evidenceSlot", evidenceSlot);
        details.put("resolution", resolution.method());
        if (resolution.task() != null) {
            details.put("taskStatus", resolution.task().getStatus());
        }
        if (linkStatus == LinkStatus.LATE) {
            details.put(
                    "lateReason",
                    resolution.task() != null && mappings.isClosed(resolution.task().getStatus())
                            ? "task_closed"
                            : "measurement_outside_window");
        }
        return details;
    }

    /** {@code method} is the audit label for how the task was found. */
    private record TaskResolution(TaskInstanceDocument task, String method) {}

    private TestResultAcknowledgement recordDuplicate(
            ExternalTestResultDocument original,
            TestResultSubmissionRequest request,
            String testType,
            Instant measuredAt,
            String headerKey,
            String effectiveKey,
            String correlation,
            Instant now) {
        ExternalTestResultEventDocument duplicate = event(
                original.getId(),
                ExternalTestResultEventDocument.EVENT_DUPLICATE_RECEIVED,
                LinkStatus.DUPLICATE,
                headerKey,
                correlation,
                now);
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("status", request.status());
        details.put("testType", testType);
        details.put("measuredAt", measuredAt.toString());
        details.put(
                "matchesOriginal",
                request.status().equals(original.getStatus())
                        && original.getTestType() != null
                        && testType.equalsIgnoreCase(original.getTestType())
                        && measuredAt.equals(original.getMeasuredAt()));
        duplicate.setDetails(details);
        eventRepository.save(duplicate);

        log.info(
                "Duplicate test result source={} externalResultId={} resultId={} matchesOriginal={}",
                original.getSourceSystem(),
                original.getExternalResultId(),
                original.getId(),
                details.get("matchesOriginal"));
        String evidenceStatus = original.getEvidenceStatus();
        if (original.getTaskId() != null && !ExternalTestResultDocument.EVIDENCE_ATTACHED.equals(evidenceStatus)) {
            evidenceStatus = evidenceService.attach(original.getId());
        }
        if (original.getTaskId() != null) {
            signalBpmnIfLinked(original.getId(), LinkStatus.fromValue(original.getLinkStatus()));
        }
        return acknowledgement(original, LinkStatus.DUPLICATE, correlation, effectiveKey, evidenceStatus);
    }

    @Autowired(required = false)
    @org.springframework.context.annotation.Lazy
    void setBpmnSignalService(ExternalTestResultBpmnSignalService bpmnSignalService) {
        this.bpmnSignalService = bpmnSignalService;
    }

    private void signalBpmnIfLinked(String resultId, LinkStatus linkStatus) {
        if (bpmnSignalService != null && linkStatus == LinkStatus.LINKED) {
            bpmnSignalService.signalIfReady(resultId);
        }
    }

    private ExternalTestResultEventDocument event(
            String resultId, String eventType, LinkStatus linkStatus, String headerKey, String correlation, Instant now) {
        ExternalTestResultEventDocument event = new ExternalTestResultEventDocument();
        event.setId(IdGenerator.newId());
        event.setTestResultId(resultId);
        event.setEventType(eventType);
        event.setLinkStatus(linkStatus.value());
        event.setIdempotencyKey(headerKey);
        event.setCorrelationId(correlation);
        event.setMessage(messageFor(linkStatus));
        event.setCreatedAt(now);
        return event;
    }

    private static TestResultAcknowledgement acknowledgement(
            ExternalTestResultDocument result,
            LinkStatus linkStatus,
            String correlation,
            String effectiveKey,
            String evidenceStatus) {
        return new TestResultAcknowledgement(
                result.getId(),
                result.getExternalResultId(),
                result.getSourceSystem(),
                result.getWorkOrderId(),
                result.getExternalOrderId(),
                result.getTaskId(),
                result.getTaskDefinitionId(),
                result.getEvidenceSlot(),
                linkStatus,
                result.getReceivedAt(),
                correlation,
                effectiveKey,
                messageFor(linkStatus),
                evidenceStatus);
    }

    private Map<String, Object> payloadOf(TestResultSubmissionRequest request) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("results", request.results() != null ? request.results() : List.of());
        payload.put("device", request.device());
        payload.put("document", request.document());
        payload.put("attributes", request.attributes() != null ? request.attributes() : Map.of());
        return objectMapper.convertValue(payload, MAP_TYPE);
    }

    private TestResultResponse toResponse(ExternalTestResultDocument result, List<TestResultEvent> history) {
        Map<String, Object> payload = result.getResultPayload() != null ? result.getResultPayload() : Map.of();
        TestDocument document = convert(payload.get("document"), TestDocument.class);
        if (document != null) {
            document = new TestDocument(
                    document.fileName(), document.contentType(), document.url(), null, document.sizeBytes());
        }
        Map<String, Object> attributes = convert(payload.get("attributes"), MAP_TYPE);
        return new TestResultResponse(
                result.getId(),
                result.getExternalResultId(),
                result.getSourceSystem(),
                result.getWorkOrderId(),
                result.getExternalOrderId(),
                result.getTaskId(),
                result.getTestType(),
                result.getTaskDefinitionId(),
                result.getEvidenceSlot(),
                result.getStatus(),
                LinkStatus.fromValue(result.getLinkStatus()),
                result.getMeasuredAt(),
                result.getReceivedAt(),
                result.getIdempotencyKey(),
                result.getCorrelationId(),
                convert(payload.get("results"), MEASUREMENTS_TYPE),
                convert(payload.get("device"), TestDevice.class),
                document,
                attributes,
                result.getEvidenceStatus(),
                result.getDocumentStatus(),
                result.getDocumentId(),
                history);
    }

    private <T> T convert(Object value, Class<T> type) {
        return value == null ? null : objectMapper.convertValue(value, type);
    }

    private <T> T convert(Object value, TypeReference<T> type) {
        return value == null ? null : objectMapper.convertValue(value, type);
    }

    private static TestResultEvent toEvent(ExternalTestResultEventDocument event) {
        return new TestResultEvent(
                event.getEventType(),
                event.getLinkStatus() != null ? LinkStatus.fromValue(event.getLinkStatus()) : null,
                event.getIdempotencyKey(),
                event.getCorrelationId(),
                event.getMessage(),
                event.getDetails() == null || event.getDetails().isEmpty() ? null : event.getDetails(),
                event.getCreatedAt());
    }

    static String evidenceSlotFor(String testType) {
        return testType == null || testType.isBlank() ? null : testType.trim().toLowerCase(Locale.ROOT);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String truncate(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }

    static String messageFor(LinkStatus status) {
        return switch (status) {
            case LINKED -> "Test result accepted and linked to task";
            case PENDING_TASK -> "Test result accepted; awaiting task association";
            case LATE -> "Test result accepted late; the task is already closed or the measurement is older than"
                    + " the late-arrival window";
            case DUPLICATE -> "Duplicate submission; original acknowledgement returned";
        };
    }
}
