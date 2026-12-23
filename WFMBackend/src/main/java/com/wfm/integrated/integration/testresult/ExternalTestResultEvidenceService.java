package com.wfm.integrated.integration.testresult;

import static com.wfm.integrated.integration.testresult.domain.ExternalTestResultDocument.DOCUMENT_ATTACHED;
import static com.wfm.integrated.integration.testresult.domain.ExternalTestResultDocument.DOCUMENT_FAILED;
import static com.wfm.integrated.integration.testresult.domain.ExternalTestResultDocument.DOCUMENT_NONE;
import static com.wfm.integrated.integration.testresult.domain.ExternalTestResultDocument.DOCUMENT_REJECTED;
import static com.wfm.integrated.integration.testresult.domain.ExternalTestResultDocument.DOCUMENT_REUSED;
import static com.wfm.integrated.integration.testresult.domain.ExternalTestResultDocument.EVIDENCE_ATTACHED;
import static com.wfm.integrated.integration.testresult.domain.ExternalTestResultDocument.EVIDENCE_FAILED;

import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.common.logging.RequestCorrelationFilter;
import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.integration.documents.DocumentAttachRequest;
import com.wfm.integrated.integration.documents.DocumentRef;
import com.wfm.integrated.integration.documents.DocumentStore;
import com.wfm.integrated.integration.testresult.TestReportValidator.TestReport;
import com.wfm.integrated.integration.testresult.TestReportValidator.Validation;
import com.wfm.integrated.integration.testresult.domain.ExternalTestResultDocument;
import com.wfm.integrated.integration.testresult.domain.ExternalTestResultEventDocument;
import com.wfm.integrated.integration.testresult.repository.ExternalTestResultEventRepository;
import com.wfm.integrated.integration.testresult.repository.ExternalTestResultRepository;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.evidence.EvidencePayload;
import com.wfm.integrated.process.evidence.EvidencePayload.DocumentReference;
import com.wfm.integrated.process.evidence.EvidencePayload.TestResult;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Writes a task-linked external test result into its task's {@code output_data.evidence.test_results}
 * and stores its report through the {@link DocumentStore}.
 *
 * <p>Each run is one transaction holding row locks on the result and the task, so concurrent results
 * for a task are appended one after another and the document, evidence entry, result status and
 * audit events are committed together. A failure rolls all of that back and marks the result
 * {@code failed} in a separate transaction; nothing here ever throws to the caller. An invalid report
 * is rejected but the measurement is still recorded. A report whose content is already stored for
 * another result on the same task is referenced instead of stored again.
 */
@Service
public class ExternalTestResultEvidenceService {

    private static final Logger log = LoggerFactory.getLogger(ExternalTestResultEvidenceService.class);

    static final int MAX_ERROR_LENGTH = 1000;
    static final String STAGE_DOCUMENT = "document";
    static final String STAGE_EVIDENCE = "evidence";

    private final ExternalTestResultRepository resultRepository;
    private final ExternalTestResultEventRepository eventRepository;
    private final TaskInstanceRepository taskRepository;
    private final DocumentStore documentStore;
    private final TestReportValidator reportValidator;
    private final TestResultDocumentProperties documentProperties;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    @Autowired
    public ExternalTestResultEvidenceService(
            ExternalTestResultRepository resultRepository,
            ExternalTestResultEventRepository eventRepository,
            TaskInstanceRepository taskRepository,
            DocumentStore documentStore,
            TestReportValidator reportValidator,
            TestResultDocumentProperties documentProperties,
            PlatformTransactionManager transactionManager) {
        this(
                resultRepository,
                eventRepository,
                taskRepository,
                documentStore,
                reportValidator,
                documentProperties,
                requiresNew(transactionManager),
                Clock.systemUTC());
    }

    ExternalTestResultEvidenceService(
            ExternalTestResultRepository resultRepository,
            ExternalTestResultEventRepository eventRepository,
            TaskInstanceRepository taskRepository,
            DocumentStore documentStore,
            TestReportValidator reportValidator,
            TestResultDocumentProperties documentProperties,
            TransactionTemplate transactionTemplate,
            Clock clock) {
        this.resultRepository = resultRepository;
        this.eventRepository = eventRepository;
        this.taskRepository = taskRepository;
        this.documentStore = documentStore;
        this.reportValidator = reportValidator;
        this.documentProperties = documentProperties;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
    }

    /**
     * Attaches the result to its task's evidence unless already attached. Returns the resulting
     * evidence status ({@code attached}, {@code failed}, or {@code pending} while the result has no
     * task), or null when the result does not exist.
     */
    public String attach(String resultId) {
        try {
            return transactionTemplate.execute(status -> attachInTransaction(resultId));
        } catch (RuntimeException ex) {
            return recordFailure(resultId, ex);
        }
    }

    private String attachInTransaction(String resultId) {
        Optional<ExternalTestResultDocument> found = resultRepository.findByIdForUpdate(resultId);
        if (found.isEmpty()) {
            return null;
        }
        ExternalTestResultDocument result = found.get();
        if (EVIDENCE_ATTACHED.equals(result.getEvidenceStatus()) || result.getTaskId() == null) {
            return result.getEvidenceStatus();
        }
        TaskInstanceDocument task = taskRepository
                .findByIdForUpdate(result.getTaskId())
                .orElseThrow(() -> new ResourceNotFoundException("Task not found: " + result.getTaskId()));
        Instant now = clock.instant();
        String correlation = correlationId();

        boolean alreadyInEvidence = EvidencePayload.fromOutputData(task.getOutputData())
                .hasExternalTestResult(result.getSourceSystem(), result.getExternalResultId());
        DocumentOutcome document = alreadyInEvidence
                ? new DocumentOutcome(Objects.requireNonNullElse(result.getDocumentStatus(), DOCUMENT_NONE), null)
                : storeDocument(result, task, correlation, now);

        if (!alreadyInEvidence) {
            TestResult entry = TestResult.external(
                    result.getExternalResultId(),
                    result.getSourceSystem(),
                    result.getTestType(),
                    result.getEvidenceSlot(),
                    result.getStatus(),
                    result.getMeasuredAt(),
                    document.reference());
            task.setOutputData(EvidencePayload.appendTestResult(task.getOutputData(), entry));
            task.setUpdatedAt(now);
            taskRepository.save(task);
        }

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("taskId", task.getId());
        details.put("evidenceSlot", result.getEvidenceSlot());
        details.put("documentStatus", document.status());
        if (document.reference() != null) {
            details.put("documentId", document.reference().documentId());
        }
        details.put("testResultCount", EvidencePayload.fromOutputData(task.getOutputData()).testResults().size());
        if (alreadyInEvidence) {
            details.put("alreadyInEvidence", true);
        }
        eventRepository.save(event(
                result,
                ExternalTestResultEventDocument.EVENT_EVIDENCE_UPDATED,
                "Test result recorded in task evidence",
                details,
                correlation,
                now));

        result.setEvidenceStatus(EVIDENCE_ATTACHED);
        result.setDocumentStatus(document.status());
        if (document.reference() != null) {
            result.setDocumentId(document.reference().documentId());
            result.setDocumentSha256(document.reference().sha256());
        }
        result.setEvidenceError(null);
        result.setEvidenceUpdatedAt(now);
        result.setUpdatedAt(now);
        resultRepository.save(result);

        log.info(
                "Recorded test result in evidence resultId={} source={} externalResultId={} taskId={} evidenceSlot={}"
                        + " documentStatus={} documentId={}",
                result.getId(),
                result.getSourceSystem(),
                result.getExternalResultId(),
                task.getId(),
                result.getEvidenceSlot(),
                document.status(),
                result.getDocumentId());
        return EVIDENCE_ATTACHED;
    }

    private DocumentOutcome storeDocument(
            ExternalTestResultDocument result, TaskInstanceDocument task, String correlation, Instant now) {
        Validation validation = reportValidator.validate(documentPayload(result));
        if (validation.absent()) {
            return new DocumentOutcome(DOCUMENT_NONE, null);
        }
        if (!validation.valid()) {
            Map<String, Object> details = new LinkedHashMap<>();
            details.put("taskId", task.getId());
            details.put("errors", validation.errors());
            eventRepository.save(event(
                    result,
                    ExternalTestResultEventDocument.EVENT_DOCUMENT_REJECTED,
                    "Test report rejected; result recorded without document",
                    details,
                    correlation,
                    now));
            log.warn(
                    "Rejected test report resultId={} source={} externalResultId={} errors={}",
                    result.getId(),
                    result.getSourceSystem(),
                    result.getExternalResultId(),
                    validation.errors());
            return new DocumentOutcome(DOCUMENT_REJECTED, null);
        }
        TestReport report = validation.report();

        Optional<DocumentOutcome> reused = reuseStoredDocument(result, task, report, correlation, now);
        if (reused.isPresent()) {
            return reused.get();
        }

        DocumentRef stored;
        try {
            stored = documentStore.attach(new DocumentAttachRequest(
                    task.getId(),
                    task.getOrderId(),
                    task.getTenantId(),
                    report.fileName(),
                    documentProperties.documentType(),
                    report.content() == null ? report.url() : null,
                    result.getSourceSystem(),
                    report.content(),
                    documentMetadata(result, report)));
        } catch (RuntimeException ex) {
            throw new DocumentAttachException(ex);
        }
        DocumentReference reference = reference(stored, report);
        Map<String, Object> details = documentDetails(task, reference);
        details.put("sizeBytes", report.content() != null ? report.content().length : null);
        eventRepository.save(event(
                result,
                ExternalTestResultEventDocument.EVENT_DOCUMENT_ATTACHED,
                "Test report attached to task",
                details,
                correlation,
                now));
        return new DocumentOutcome(DOCUMENT_ATTACHED, reference);
    }

    private Optional<DocumentOutcome> reuseStoredDocument(
            ExternalTestResultDocument result,
            TaskInstanceDocument task,
            TestReport report,
            String correlation,
            Instant now) {
        Optional<ExternalTestResultDocument> holder =
                resultRepository.findFirstByTaskIdAndDocumentSha256AndDocumentIdIsNotNullAndIdNot(
                        task.getId(), report.sha256(), result.getId());
        if (holder.isEmpty()) {
            return Optional.empty();
        }
        DocumentRef existing;
        try {
            existing = documentStore.resolve(holder.get().getDocumentId());
        } catch (ResourceNotFoundException gone) {
            return Optional.empty();
        } catch (RuntimeException ex) {
            throw new DocumentAttachException(ex);
        }
        DocumentReference reference = reference(existing, report);
        Map<String, Object> details = documentDetails(task, reference);
        details.put("reusedFromResultId", holder.get().getId());
        eventRepository.save(event(
                result,
                ExternalTestResultEventDocument.EVENT_DOCUMENT_REUSED,
                "Identical test report already attached to task; existing document referenced",
                details,
                correlation,
                now));
        return Optional.of(new DocumentOutcome(DOCUMENT_REUSED, reference));
    }

    private String recordFailure(String resultId, RuntimeException ex) {
        boolean documentStage = ex instanceof DocumentAttachException;
        Throwable cause = documentStage && ex.getCause() != null ? ex.getCause() : ex;
        String error = truncate(cause.getClass().getSimpleName() + ": " + cause.getMessage());
        log.warn(
                "Could not record test result in evidence resultId={} stage={}: {}",
                resultId,
                documentStage ? STAGE_DOCUMENT : STAGE_EVIDENCE,
                error,
                cause);
        try {
            transactionTemplate.executeWithoutResult(status -> resultRepository.findById(resultId).ifPresent(result -> {
                Instant now = clock.instant();
                result.setEvidenceStatus(EVIDENCE_FAILED);
                if (documentStage) {
                    result.setDocumentStatus(DOCUMENT_FAILED);
                }
                result.setEvidenceError(error);
                result.setEvidenceUpdatedAt(now);
                result.setUpdatedAt(now);
                resultRepository.save(result);
                Map<String, Object> details = new LinkedHashMap<>();
                details.put("taskId", result.getTaskId());
                details.put("stage", documentStage ? STAGE_DOCUMENT : STAGE_EVIDENCE);
                details.put("error", error);
                eventRepository.save(event(
                        result,
                        ExternalTestResultEventDocument.EVENT_EVIDENCE_ATTACH_FAILED,
                        documentStage
                                ? "Test report could not be stored; evidence not updated"
                                : "Test result could not be recorded in task evidence",
                        details,
                        correlationId(),
                        now));
            }));
        } catch (RuntimeException statusFailure) {
            log.error(
                    "Could not record evidence failure for test result resultId={}: {}",
                    resultId,
                    statusFailure.getMessage(),
                    statusFailure);
        }
        return EVIDENCE_FAILED;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> documentPayload(ExternalTestResultDocument result) {
        Map<String, Object> payload = result.getResultPayload();
        return payload != null && payload.get("document") instanceof Map<?, ?> document
                ? (Map<String, Object>) document
                : null;
    }

    private Map<String, Object> documentMetadata(ExternalTestResultDocument result, TestReport report) {
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("category", documentProperties.documentType());
        metadata.put("sourceSystem", result.getSourceSystem());
        metadata.put("externalResultId", result.getExternalResultId());
        metadata.put("testType", result.getTestType());
        metadata.put("evidenceSlot", result.getEvidenceSlot());
        metadata.put("contentType", report.contentType());
        metadata.put("sha256", report.sha256());
        return metadata;
    }

    private static DocumentReference reference(DocumentRef ref, TestReport report) {
        return new DocumentReference(
                ref.id(), ref.filename(), report.contentType(), ref.provider(), ref.url(), report.sha256());
    }

    private static Map<String, Object> documentDetails(TaskInstanceDocument task, DocumentReference reference) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("taskId", task.getId());
        details.put("documentId", reference.documentId());
        details.put("filename", reference.filename());
        details.put("contentType", reference.contentType());
        details.put("provider", reference.provider());
        details.put("sha256", reference.sha256());
        return details;
    }

    private static ExternalTestResultEventDocument event(
            ExternalTestResultDocument result,
            String eventType,
            String message,
            Map<String, Object> details,
            String correlation,
            Instant now) {
        ExternalTestResultEventDocument event = new ExternalTestResultEventDocument();
        event.setId(IdGenerator.newId());
        event.setTestResultId(result.getId());
        event.setEventType(eventType);
        event.setLinkStatus(result.getLinkStatus());
        event.setCorrelationId(correlation);
        event.setMessage(message);
        event.setDetails(details);
        event.setCreatedAt(now);
        return event;
    }

    private static String correlationId() {
        String correlation = MDC.get(RequestCorrelationFilter.MDC_KEY);
        return correlation != null && correlation.length() > ExternalTestResultService.MAX_CORRELATION_ID_LENGTH
                ? correlation.substring(0, ExternalTestResultService.MAX_CORRELATION_ID_LENGTH)
                : correlation;
    }

    private static String truncate(String value) {
        return value.length() <= MAX_ERROR_LENGTH ? value : value.substring(0, MAX_ERROR_LENGTH);
    }

    private static TransactionTemplate requiresNew(PlatformTransactionManager transactionManager) {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return template;
    }

    /** {@code reference} is null when no document was stored or reused. */
    private record DocumentOutcome(String status, DocumentReference reference) {}

    /** Marks a {@link DocumentStore} failure so it is reported against the document stage. */
    private static final class DocumentAttachException extends RuntimeException {
        DocumentAttachException(RuntimeException cause) {
            super(cause.getMessage(), cause);
        }
    }
}
