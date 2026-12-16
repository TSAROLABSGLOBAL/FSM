package com.wfm.integrated.integration.documents;

import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.config.DocumentIntegrationProperties;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import com.wfm.integrated.task.domain.TaskDocumentDocument;
import com.wfm.integrated.task.repository.TaskDocumentRepository;
import com.wfm.integrated.testsupport.MockGateway;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.client.RestClient;

@ExtendWith(MockitoExtension.class)
class PlanningDocumentServiceTest {

    @RegisterExtension
    static final WireMockExtension WM = MockGateway.extension();

    @Mock
    private TaskInstanceRepository taskRepository;

    @Mock
    private TaskDocumentRepository documentRepository;

    private PlanningDocumentService service;
    private LocalDocumentStore localStore;

    @BeforeEach
    void setUp() {
        DocumentNomenclatureValidator validator =
                new DocumentNomenclatureValidator(
                        true, DocumentNomenclatureValidator.DEFAULT_PATTERN);
        localStore =
                new LocalDocumentStore(
                        documentRepository,
                        validator,
                        Path.of(System.getProperty("java.io.tmpdir"), "wfm-test-docs"));
        DocumentIntegrationProperties props =
                new DocumentIntegrationProperties(
                        "local",
                        null,
                        new DocumentIntegrationProperties.Nomenclature(
                                true, DocumentNomenclatureValidator.DEFAULT_PATTERN),
                        new DocumentIntegrationProperties.SharePoint(
                                WM.baseUrl(),
                                "/sites/wfm",
                                "drive-1",
                                "/sharepoint/documents",
                                null));
        @SuppressWarnings("unchecked")
        org.springframework.beans.factory.ObjectProvider<com.wfm.integrated.integration.planning.PlanningWorkflowAdvanceService>
                advanceProvider =
                        mock(org.springframework.beans.factory.ObjectProvider.class);
        when(advanceProvider.getIfAvailable()).thenReturn(null);
        service =
                new PlanningDocumentService(
                        localStore, props, taskRepository, documentRepository, advanceProvider);
    }

    @Test
    void attach_validName_persistsAndRecordsPlanningOutput() {
        TaskInstanceDocument task = task("t1", "WO-1");
        when(taskRepository.findById("t1")).thenReturn(Optional.of(task));
        when(taskRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(documentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var result =
                service.attachPlanningDocument(
                        "t1",
                        "default",
                        "WO-1_t1_planning_v1_approved.pdf",
                        "https://files/plan.pdf",
                        "planning",
                        "dispatcher");

        assertThat(result.get("document")).isInstanceOf(java.util.Map.class);
        @SuppressWarnings("unchecked")
        var planning = (java.util.Map<String, Object>) result.get("planning");
        assertThat(planning).containsEntry("documentFilename", "WO-1_t1_planning_v1_approved.pdf");
        assertThat(planning).containsEntry("nomenclatureValid", true);
        ArgumentCaptor<TaskDocumentDocument> captor =
                ArgumentCaptor.forClass(TaskDocumentDocument.class);
        verify(documentRepository).save(captor.capture());
        assertThat(captor.getValue().getNomenclatureValid()).isTrue();
        assertThat(captor.getValue().getExternalRef()).isEqualTo("https://files/plan.pdf");
    }

    @Test
    void attach_invalidName_rejectsAndKeepsPlanningPending() {
        TaskInstanceDocument task = task("t1", "WO-1");
        task.setOperationalPhase("planning_pending");
        when(taskRepository.findById("t1")).thenReturn(Optional.of(task));
        when(taskRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        assertThatThrownBy(
                        () ->
                                service.attachPlanningDocument(
                                        "t1",
                                        "default",
                                        "bad-name.pdf",
                                        null,
                                        "planning",
                                        "dispatcher"))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Invalid planning document name");

        assertThat(task.getOperationalPhase()).isEqualTo("planning_pending");
        verify(documentRepository, never()).save(any());
    }

    @Test
    void list_returnsEmptyWhenFilenameLacksApprovedSuffix() {
        TaskInstanceDocument task = task("t1", "WO-1");
        when(taskRepository.findById("t1")).thenReturn(Optional.of(task));

        TaskDocumentDocument doc = new TaskDocumentDocument();
        doc.setId("d1");
        doc.setTaskId("t1");
        doc.setFilename("WO-1_t1_planning_v1.pdf");
        doc.setDocumentType("planning");
        doc.setProvider("local");
        doc.setNomenclatureValid(true);
        doc.setCreatedAt(Instant.now());
        when(documentRepository.findByTaskIdOrderByCreatedAtAsc("t1")).thenReturn(List.of(doc));

        assertThat(service.listPlanningDocuments("t1")).isEmpty();
    }

    @Test
    void list_returnsDocsWhenFilenameEndsWithApproved() {
        TaskInstanceDocument task = task("t1", "WO-1");
        when(taskRepository.findById("t1")).thenReturn(Optional.of(task));

        TaskDocumentDocument doc = new TaskDocumentDocument();
        doc.setId("d1");
        doc.setTaskId("t1");
        doc.setFilename("WO-1_t1_planning_v1_approved.pdf");
        doc.setDocumentType("planning");
        doc.setProvider("local");
        doc.setNomenclatureValid(true);
        doc.setCreatedAt(Instant.now());
        when(documentRepository.findByTaskIdOrderByCreatedAtAsc("t1")).thenReturn(List.of(doc));

        var listed = service.listPlanningDocuments("t1");
        assertThat(listed).hasSize(1);
        assertThat(listed.get(0)).containsEntry("filename", "WO-1_t1_planning_v1_approved.pdf");
    }

    @Test
    void sharePointStore_postsToWireMock() {
        DocumentNomenclatureValidator validator =
                new DocumentNomenclatureValidator(
                        true, DocumentNomenclatureValidator.DEFAULT_PATTERN);
        SharePointDocumentStore store =
                new SharePointDocumentStore(
                        documentRepository,
                        validator,
                        new DocumentIntegrationProperties.SharePoint(
                                WM.baseUrl(),
                                "/sites/wfm",
                                "drive-1",
                                "/sharepoint/documents",
                                null),
                        RestClient.builder());
        when(documentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        DocumentRef ref =
                store.attach(
                        DocumentAttachRequest.planningRef(
                                "t1",
                                "WO-1",
                                "default",
                                "WO-1_t1_planning_v1_approved.pdf",
                                null,
                                "system"));

        WM.verify(postRequestedFor(urlPathEqualTo("/sharepoint/documents")));
        assertThat(ref.provider()).isEqualTo("sharepoint");
        assertThat(ref.nomenclatureValid()).isTrue();
    }

    private static TaskInstanceDocument task(String id, String orderId) {
        TaskInstanceDocument doc = new TaskInstanceDocument();
        doc.setId(id);
        doc.setOrderId(orderId);
        doc.setTenantId("default");
        doc.setStatus("pending");
        doc.setOperationalPhase("planning_pending");
        doc.setOutputData(new HashMap<>());
        doc.setCreatedAt(Instant.now());
        doc.setUpdatedAt(Instant.now());
        return doc;
    }
}
