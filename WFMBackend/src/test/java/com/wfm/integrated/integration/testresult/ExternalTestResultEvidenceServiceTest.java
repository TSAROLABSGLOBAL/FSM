package com.wfm.integrated.integration.testresult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.wfm.integrated.integration.documents.DocumentAttachRequest;
import com.wfm.integrated.integration.documents.DocumentRef;
import com.wfm.integrated.integration.documents.DocumentStore;
import com.wfm.integrated.integration.testresult.domain.ExternalTestResultDocument;
import com.wfm.integrated.integration.testresult.domain.ExternalTestResultEventDocument;
import com.wfm.integrated.integration.testresult.repository.ExternalTestResultEventRepository;
import com.wfm.integrated.integration.testresult.repository.ExternalTestResultRepository;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.evidence.EvidencePayload;
import com.wfm.integrated.process.evidence.EvidencePayload.TestResult;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@ExtendWith(MockitoExtension.class)
class ExternalTestResultEvidenceServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-17T15:00:00Z");
    private static final Instant MEASURED_AT = Instant.parse("2026-12-17T14:32:05Z");
    private static final String RESULT_ID = "cccccccccccccccccccccccc";
    private static final String ORDER_ID = "aaaaaaaaaaaaaaaaaaaaaaaa";
    private static final String TASK_ID = "bbbbbbbbbbbbbbbbbbbbbbbb";
    private static final String SOURCE = "EXFO-TestCloud";
    private static final byte[] PDF = "%PDF-1.7 otdr".getBytes(StandardCharsets.US_ASCII);

    @Mock
    private ExternalTestResultRepository resultRepository;

    @Mock
    private ExternalTestResultEventRepository eventRepository;

    @Mock
    private TaskInstanceRepository taskRepository;

    @Mock
    private DocumentStore documentStore;

    private ExternalTestResultEvidenceService service;

    @BeforeEach
    void setUp() {
        service = new ExternalTestResultEvidenceService(
                resultRepository,
                eventRepository,
                taskRepository,
                documentStore,
                new TestReportValidator(TestResultDocumentProperties.defaults()),
                TestResultDocumentProperties.defaults(),
                new TransactionTemplate(mock(PlatformTransactionManager.class)),
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static Map<String, Object> pdfDocument(String fileName) {
        Map<String, Object> document = new LinkedHashMap<>();
        document.put("fileName", fileName);
        document.put("contentType", "application/pdf");
        document.put("contentBase64", Base64.getEncoder().encodeToString(PDF));
        return document;
    }

    private static ExternalTestResultDocument result(String externalResultId, Map<String, Object> document) {
        ExternalTestResultDocument result = new ExternalTestResultDocument();
        result.setId(RESULT_ID);
        result.setExternalResultId(externalResultId);
        result.setSourceSystem(SOURCE);
        result.setWorkOrderId(ORDER_ID);
        result.setTaskId(TASK_ID);
        result.setTestType("OTDR");
        result.setEvidenceSlot("otdr");
        result.setStatus("passed");
        result.setLinkStatus("linked");
        result.setMeasuredAt(MEASURED_AT);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("document", document);
        result.setResultPayload(payload);
        return result;
    }

    private static TaskInstanceDocument taskWithTechnicianEvidence() {
        Map<String, Object> evidence = new LinkedHashMap<>();
        evidence.put("photos", new ArrayList<>(List.of("photo-1")));
        evidence.put("test_results", new ArrayList<>(List.of(Map.of("name", "rx_power", "value", "-18", "passed", true))));
        Map<String, Object> output = new LinkedHashMap<>();
        output.put("evidence", evidence);
        TaskInstanceDocument task = new TaskInstanceDocument();
        task.setId(TASK_ID);
        task.setOrderId(ORDER_ID);
        task.setTenantId("default");
        task.setOutputData(output);
        return task;
    }

    private TaskInstanceDocument given(ExternalTestResultDocument result) {
        TaskInstanceDocument task = taskWithTechnicianEvidence();
        when(resultRepository.findByIdForUpdate(RESULT_ID)).thenReturn(Optional.of(result));
        when(taskRepository.findByIdForUpdate(TASK_ID)).thenReturn(Optional.of(task));
        return task;
    }

    private static DocumentRef storedRef(String documentId) {
        return new DocumentRef(
                documentId, TASK_ID, "otdr.pdf", "test_report", "local", null,
                "/api/v1/tasks/storage/" + documentId + "/otdr.pdf", false, Map.of());
    }

    private List<ExternalTestResultEventDocument> savedEvents() {
        ArgumentCaptor<ExternalTestResultEventDocument> captor =
                ArgumentCaptor.forClass(ExternalTestResultEventDocument.class);
        verify(eventRepository, org.mockito.Mockito.atLeastOnce()).save(captor.capture());
        return captor.getAllValues();
    }

    private static List<String> eventTypes(List<ExternalTestResultEventDocument> events) {
        return events.stream().map(ExternalTestResultEventDocument::getEventType).toList();
    }

    @Test
    void attach_storesReportAndAppendsEvidenceWithoutTouchingTechnicianEvidence() {
        ExternalTestResultDocument result = result("OTDR-1", pdfDocument("otdr.pdf"));
        TaskInstanceDocument task = given(result);
        when(documentStore.attach(any())).thenReturn(storedRef("doc-1"));

        assertThat(service.attach(RESULT_ID)).isEqualTo("attached");

        ArgumentCaptor<DocumentAttachRequest> request = ArgumentCaptor.forClass(DocumentAttachRequest.class);
        verify(documentStore).attach(request.capture());
        assertThat(request.getValue().taskId()).isEqualTo(TASK_ID);
        assertThat(request.getValue().workOrderId()).isEqualTo(ORDER_ID);
        assertThat(request.getValue().documentType()).isEqualTo("test_report");
        assertThat(request.getValue().uploadedBy()).isEqualTo(SOURCE);
        assertThat(request.getValue().content()).isEqualTo(PDF);
        assertThat(request.getValue().metadata())
                .containsEntry("externalResultId", "OTDR-1")
                .containsEntry("evidenceSlot", "otdr");

        verify(taskRepository).save(task);
        EvidencePayload evidence = EvidencePayload.fromOutputData(task.getOutputData());
        assertThat(evidence.photos()).containsExactly("photo-1");
        assertThat(evidence.testResults()).hasSize(2);
        TestResult external = evidence.testResults().get(1);
        assertThat(external.isSameExternalResult(SOURCE, "OTDR-1")).isTrue();
        assertThat(external.evidenceSlot()).isEqualTo("otdr");
        assertThat(external.status()).isEqualTo("passed");
        assertThat(external.measuredAt()).isEqualTo(MEASURED_AT);
        assertThat(external.documentRef().documentId()).isEqualTo("doc-1");
        assertThat(external.documentRef().contentType()).isEqualTo("application/pdf");
        assertThat(external.documentRef().sha256()).isEqualTo(TestReportValidator.sha256(PDF));

        assertThat(result.getEvidenceStatus()).isEqualTo("attached");
        assertThat(result.getDocumentStatus()).isEqualTo("attached");
        assertThat(result.getDocumentId()).isEqualTo("doc-1");
        assertThat(result.getDocumentSha256()).isEqualTo(TestReportValidator.sha256(PDF));
        assertThat(result.getEvidenceUpdatedAt()).isEqualTo(NOW);
        verify(resultRepository).save(result);

        List<ExternalTestResultEventDocument> events = savedEvents();
        assertThat(eventTypes(events)).containsExactly("document_attached", "evidence_updated");
        assertThat(events.get(0).getDetails()).containsEntry("documentId", "doc-1").containsEntry("sizeBytes", PDF.length);
        assertThat(events.get(1).getDetails())
                .containsEntry("taskId", TASK_ID)
                .containsEntry("evidenceSlot", "otdr")
                .containsEntry("documentStatus", "attached")
                .containsEntry("testResultCount", 2);
        assertThat(events).allSatisfy(e -> assertThat(e.getLinkStatus()).isEqualTo("linked"));
    }

    @Test
    void attach_resultWithoutDocument_recordsEvidenceOnly() {
        ExternalTestResultDocument result = result("OTDR-2", null);
        TaskInstanceDocument task = given(result);

        assertThat(service.attach(RESULT_ID)).isEqualTo("attached");

        verifyNoInteractions(documentStore);
        assertThat(result.getDocumentStatus()).isEqualTo("none");
        assertThat(EvidencePayload.fromOutputData(task.getOutputData()).testResults().get(1).documentRef()).isNull();
        assertThat(eventTypes(savedEvents())).containsExactly("evidence_updated");
    }

    @Test
    void attach_sameReportAlreadyStoredForAnotherResultOnTask_reusesDocument() {
        ExternalTestResultDocument result = result("OLTS-1", pdfDocument("olts.pdf"));
        TaskInstanceDocument task = given(result);
        ExternalTestResultDocument holder = result("OTDR-1", null);
        holder.setId("dddddddddddddddddddddddd");
        holder.setDocumentId("doc-1");
        when(resultRepository.findFirstByTaskIdAndDocumentSha256AndDocumentIdIsNotNullAndIdNot(
                        TASK_ID, TestReportValidator.sha256(PDF), RESULT_ID))
                .thenReturn(Optional.of(holder));
        when(documentStore.resolve("doc-1")).thenReturn(storedRef("doc-1"));

        assertThat(service.attach(RESULT_ID)).isEqualTo("attached");

        verify(documentStore, never()).attach(any());
        assertThat(result.getDocumentStatus()).isEqualTo("reused");
        assertThat(result.getDocumentId()).isEqualTo("doc-1");
        assertThat(EvidencePayload.fromOutputData(task.getOutputData()).testResults().get(1).documentRef().documentId())
                .isEqualTo("doc-1");
        List<ExternalTestResultEventDocument> events = savedEvents();
        assertThat(eventTypes(events)).containsExactly("document_reused", "evidence_updated");
        assertThat(events.getFirst().getDetails()).containsEntry("reusedFromResultId", holder.getId());
    }

    @Test
    void attach_invalidReport_recordsMeasurementWithoutDocumentAndAuditsRejection() {
        ExternalTestResultDocument result = result("OTDR-3", pdfDocument("otdr.exe"));
        TaskInstanceDocument task = given(result);

        assertThat(service.attach(RESULT_ID)).isEqualTo("attached");

        verifyNoInteractions(documentStore);
        assertThat(result.getDocumentStatus()).isEqualTo("rejected");
        assertThat(result.getDocumentId()).isNull();
        TestResult external = EvidencePayload.fromOutputData(task.getOutputData()).testResults().get(1);
        assertThat(external.isSameExternalResult(SOURCE, "OTDR-3")).isTrue();
        assertThat(external.documentRef()).isNull();
        List<ExternalTestResultEventDocument> events = savedEvents();
        assertThat(eventTypes(events)).containsExactly("document_rejected", "evidence_updated");
        assertThat((List<?>) events.getFirst().getDetails().get("errors"))
                .singleElement()
                .asString()
                .contains("unsupported file type 'otdr.exe'");
    }

    @Test
    void attach_documentStoreFails_marksResultFailedAndLeavesEvidenceUntouched() {
        ExternalTestResultDocument result = result("OTDR-4", pdfDocument("otdr.pdf"));
        TaskInstanceDocument task = given(result);
        Map<String, Object> evidenceBefore = new LinkedHashMap<>(task.getOutputData());
        when(documentStore.attach(any())).thenThrow(new IllegalStateException("Failed to store document locally"));
        ExternalTestResultDocument reloaded = result("OTDR-4", pdfDocument("otdr.pdf"));
        when(resultRepository.findById(RESULT_ID)).thenReturn(Optional.of(reloaded));

        assertThat(service.attach(RESULT_ID)).isEqualTo("failed");

        verify(taskRepository, never()).save(any());
        assertThat(task.getOutputData()).isEqualTo(evidenceBefore);
        verify(resultRepository).save(reloaded);
        assertThat(reloaded.getEvidenceStatus()).isEqualTo("failed");
        assertThat(reloaded.getDocumentStatus()).isEqualTo("failed");
        assertThat(reloaded.getEvidenceError()).isEqualTo("IllegalStateException: Failed to store document locally");
        List<ExternalTestResultEventDocument> events = savedEvents();
        assertThat(eventTypes(events)).containsExactly("evidence_attach_failed");
        assertThat(events.getFirst().getDetails())
                .containsEntry("stage", "document")
                .containsEntry("taskId", TASK_ID)
                .containsEntry("error", "IllegalStateException: Failed to store document locally");
    }

    @Test
    void attach_evidenceSaveFails_marksResultFailedAtEvidenceStage() {
        ExternalTestResultDocument result = result("OTDR-5", null);
        given(result);
        when(taskRepository.save(any())).thenThrow(new IllegalStateException("db down"));
        ExternalTestResultDocument reloaded = result("OTDR-5", null);
        when(resultRepository.findById(RESULT_ID)).thenReturn(Optional.of(reloaded));

        assertThat(service.attach(RESULT_ID)).isEqualTo("failed");

        assertThat(reloaded.getEvidenceStatus()).isEqualTo("failed");
        assertThat(reloaded.getDocumentStatus()).isNull();
        assertThat(savedEvents().getLast().getDetails()).containsEntry("stage", "evidence");
    }

    @Test
    void attach_failureCannotBeRecorded_stillReturnsFailedWithoutThrowing() {
        ExternalTestResultDocument result = result("OTDR-6", pdfDocument("otdr.pdf"));
        given(result);
        when(documentStore.attach(any())).thenThrow(new IllegalStateException("store down"));
        when(resultRepository.findById(RESULT_ID)).thenThrow(new IllegalStateException("db down"));

        assertThat(service.attach(RESULT_ID)).isEqualTo("failed");
    }

    @Test
    void attach_alreadyAttached_isNoOp() {
        ExternalTestResultDocument result = result("OTDR-7", pdfDocument("otdr.pdf"));
        result.setEvidenceStatus("attached");
        when(resultRepository.findByIdForUpdate(RESULT_ID)).thenReturn(Optional.of(result));

        assertThat(service.attach(RESULT_ID)).isEqualTo("attached");

        verifyNoInteractions(taskRepository, documentStore, eventRepository);
    }

    @Test
    void attach_resultWithoutTask_staysPending() {
        ExternalTestResultDocument result = result("OTDR-8", pdfDocument("otdr.pdf"));
        result.setTaskId(null);
        when(resultRepository.findByIdForUpdate(RESULT_ID)).thenReturn(Optional.of(result));

        assertThat(service.attach(RESULT_ID)).isEqualTo("pending");

        verifyNoInteractions(taskRepository, documentStore, eventRepository);
    }

    @Test
    void attach_unknownResult_returnsNull() {
        assertThat(service.attach(RESULT_ID)).isNull();
    }

    @Test
    void attach_resultAlreadyInTaskEvidence_doesNotAddSecondEntryOrDocument() {
        ExternalTestResultDocument result = result("OTDR-9", pdfDocument("otdr.pdf"));
        TaskInstanceDocument task = given(result);
        task.setOutputData(EvidencePayload.appendTestResult(
                task.getOutputData(),
                TestResult.external("OTDR-9", SOURCE, "OTDR", "otdr", "passed", MEASURED_AT, null)));

        assertThat(service.attach(RESULT_ID)).isEqualTo("attached");

        verifyNoInteractions(documentStore);
        verify(taskRepository, never()).save(any());
        assertThat(EvidencePayload.fromOutputData(task.getOutputData()).testResults()).hasSize(2);
        assertThat(savedEvents().getFirst().getDetails()).containsEntry("alreadyInEvidence", true);
    }
}
