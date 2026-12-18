package com.wfm.integrated.integration.testresult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.integration.documents.DocumentStore;
import com.wfm.integrated.process.evidence.EvidencePayload;
import com.wfm.integrated.process.evidence.EvidencePayload.TestResult;
import com.wfm.integrated.process.service.ProcessService;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.TaskInstanceCreate;
import com.wfm.integrated.testsupport.PostgresIntegrationTest;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Full context with PostgreSQL and the local {@link DocumentStore}: reports are stored as task
 * documents and results are recorded in {@code output_data.evidence.test_results} next to the
 * technician's evidence.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = "wfm.integration.ingest.api-key=" + ExternalTestResultEvidenceIntegrationTest.API_KEY)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ExternalTestResultEvidenceIntegrationTest extends PostgresIntegrationTest {

    static final String API_KEY = "test-results-evidence-key";
    private static final String URL = "/integration/test-results";
    private static final String SOURCE = "Viavi-StrataSync";
    private static final String TASK_DEFINITION = "fiber_acceptance_test";
    private static final String TECHNICIAN_EVIDENCE = """
            {"evidence": {"photos": ["tech-photo-1", "tech-photo-2"], "installed_serials": ["SN-ONT-1"],
                          "test_results": [{"name": "rx_power", "value": "-18.2", "passed": true}],
                          "vision_tags": ["ont_mounted"]},
             "manual_audit": {"decision": "approved"}}
            """;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ProcessService processService;

    @MockitoSpyBean
    private DocumentStore documentStore;

    private String orderId;
    private String taskId;

    @BeforeEach
    void createWorkOrderAndTaskWithTechnicianEvidence() {
        orderId = insertOrder();
        taskId = IdGenerator.newId();
        jdbcTemplate.update(
                "INSERT INTO task_instances (id, tenant_id, order_id, task_definition_id, status, output_data,"
                        + " created_at, updated_at) VALUES (?, 'default', ?, ?, 'in_progress', ?::jsonb, now(), now())",
                taskId,
                orderId,
                TASK_DEFINITION,
                TECHNICIAN_EVIDENCE);
    }

    @AfterEach
    void resetDocumentStore() {
        reset(documentStore);
    }

    private String insertOrder() {
        String id = IdGenerator.newId();
        jdbcTemplate.update(
                "INSERT INTO orders (id, tenant_id, external_id, created_at, updated_at) VALUES (?, 'default', ?, now(), now())",
                id,
                "OSM-" + id);
        return id;
    }

    private static String pdf(String text) {
        return Base64.getEncoder().encodeToString(("%PDF-1.7\n" + text).getBytes(StandardCharsets.US_ASCII));
    }

    private static String body(
            String externalResultId, String workOrderId, String taskRef, String testType, String document) {
        return """
                {"externalResultId": "%s", "sourceSystem": "%s", "workOrderId": "%s",
                 "taskId": %s, "testType": "%s", "status": "passed", "measuredAt": "%s",
                 "results": [{"name": "loss", "value": 0.2, "unit": "dB"}], "document": %s}
                """.formatted(
                externalResultId,
                SOURCE,
                workOrderId,
                taskRef == null ? "null" : "\"" + taskRef + "\"",
                testType,
                Instant.now().minus(5, ChronoUnit.MINUTES),
                document);
    }

    private String bodyFor(String externalResultId, String testType, String document) {
        return body(externalResultId, orderId, taskId, testType, document);
    }

    private static String pdfDocument(String fileName, String content) {
        return """
                {"fileName": "%s", "contentType": "application/pdf", "contentBase64": "%s"}
                """.formatted(fileName, content);
    }

    private ResultActions submit(String json) throws Exception {
        return mockMvc.perform(post(URL)
                .header("X-API-Key", API_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private JsonNode json(ResultActions actions) throws Exception {
        return objectMapper.readTree(actions.andReturn().getResponse().getContentAsString());
    }

    private static String newExternalId() {
        return "IT-" + UUID.randomUUID();
    }

    private Map<String, Object> outputData(String task) throws Exception {
        String raw = jdbcTemplate.queryForObject("SELECT output_data::text FROM task_instances WHERE id = ?", String.class, task);
        return objectMapper.readValue(raw, new TypeReference<>() {});
    }

    private EvidencePayload evidence(String task) throws Exception {
        return EvidencePayload.fromOutputData(outputData(task));
    }

    private List<Map<String, Object>> testReports(String task) {
        return jdbcTemplate.queryForList(
                "SELECT id, filename, document_type, provider, file_size, uploaded_by FROM task_documents"
                        + " WHERE task_id = ? AND document_type = 'test_report' ORDER BY created_at",
                task);
    }

    private Map<String, Object> resultRow(String resultId) {
        return jdbcTemplate.queryForMap(
                "SELECT evidence_status, document_status, document_id, document_sha256, evidence_error"
                        + " FROM external_test_results WHERE id = ?",
                resultId);
    }

    private List<String> eventTypes(String resultId) {
        return jdbcTemplate.queryForList(
                "SELECT event_type FROM external_test_result_events WHERE test_result_id = ? ORDER BY created_at, event_type",
                String.class,
                resultId);
    }

    private void assertTechnicianEvidenceIntact(String task) throws Exception {
        Map<String, Object> output = outputData(task);
        assertThat(output).containsEntry("manual_audit", Map.of("decision", "approved"));
        @SuppressWarnings("unchecked")
        Map<String, Object> evidence = (Map<String, Object>) output.get("evidence");
        assertThat(evidence)
                .containsEntry("photos", List.of("tech-photo-1", "tech-photo-2"))
                .containsEntry("installed_serials", List.of("SN-ONT-1"))
                .containsEntry("vision_tags", List.of("ont_mounted"));
        assertThat(((List<?>) evidence.get("test_results")).getFirst())
                .isEqualTo(Map.of("name", "rx_power", "value", "-18.2", "passed", true));
    }

    @Test
    void submit_withPdfReport_storesDocumentAndRecordsResultInEvidence() throws Exception {
        String externalResultId = newExternalId();

        String resultId = json(submit(bodyFor(externalResultId, "OTDR", pdfDocument("otdr-trace.pdf", pdf("otdr"))))
                        .andExpect(status().isAccepted())
                        .andExpect(jsonPath("$.linkStatus").value("linked"))
                        .andExpect(jsonPath("$.evidenceStatus").value("attached")))
                .get("resultId")
                .asText();

        List<Map<String, Object>> reports = testReports(taskId);
        assertThat(reports).singleElement().satisfies(doc -> assertThat(doc)
                .containsEntry("filename", "otdr-trace.pdf")
                .containsEntry("provider", "local")
                .containsEntry("uploaded_by", SOURCE)
                .containsEntry("file_size", (long) ("%PDF-1.7\notdr").length()));
        String documentId = (String) reports.getFirst().get("id");

        assertTechnicianEvidenceIntact(taskId);
        EvidencePayload evidence = evidence(taskId);
        assertThat(evidence.testResults()).hasSize(2);
        TestResult external = evidence.testResults().get(1);
        assertThat(external.isSameExternalResult(SOURCE, externalResultId)).isTrue();
        assertThat(external.testType()).isEqualTo("OTDR");
        assertThat(external.evidenceSlot()).isEqualTo("otdr");
        assertThat(external.status()).isEqualTo("passed");
        assertThat(external.passed()).isTrue();
        assertThat(external.measuredAt()).isNotNull();
        assertThat(external.documentRef().documentId()).isEqualTo(documentId);
        assertThat(external.documentRef().url()).contains(documentId);

        assertThat(resultRow(resultId))
                .containsEntry("evidence_status", "attached")
                .containsEntry("document_status", "attached")
                .containsEntry("document_id", documentId);
        assertThat(eventTypes(resultId)).containsExactlyInAnyOrder("received", "document_attached", "evidence_updated");

        mockMvc.perform(get(URL + "/" + resultId).header("X-API-Key", API_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.evidenceStatus").value("attached"))
                .andExpect(jsonPath("$.documentStatus").value("attached"))
                .andExpect(jsonPath("$.documentId").value(documentId));
    }

    @Test
    void multipleResults_accumulateInEvidenceWithoutOverwriting() throws Exception {
        String otdr = newExternalId();
        String olts = newExternalId();
        String speed = newExternalId();

        submit(bodyFor(otdr, "OTDR", pdfDocument("otdr.pdf", pdf("otdr")))).andExpect(status().isAccepted());
        submit(bodyFor(olts, "OLTS", """
                {"fileName": "olts.csv", "contentType": "text/csv", "contentBase64": "%s"}
                """.formatted(Base64.getEncoder().encodeToString("fiber,loss\n1,0.2\n".getBytes(StandardCharsets.UTF_8)))))
                .andExpect(jsonPath("$.evidenceStatus").value("attached"));
        submit(bodyFor(speed, "SPEED_TEST", "null")).andExpect(jsonPath("$.evidenceStatus").value("attached"));

        assertTechnicianEvidenceIntact(taskId);
        assertThat(evidence(taskId).testResults())
                .extracting(TestResult::externalResultId, TestResult::evidenceSlot)
                .containsExactly(tuple(null, null), tuple(otdr, "otdr"), tuple(olts, "olts"), tuple(speed, "speed_test"));
        assertThat(testReports(taskId)).extracting(doc -> doc.get("filename")).containsExactly("otdr.pdf", "olts.csv");
    }

    @Test
    void duplicateSubmission_doesNotAttachDocumentOrEvidenceTwice() throws Exception {
        String json = bodyFor(newExternalId(), "OTDR", pdfDocument("otdr.pdf", pdf("dup")));
        String resultId = json(submit(json)).get("resultId").asText();

        submit(json)
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.linkStatus").value("duplicate"))
                .andExpect(jsonPath("$.resultId").value(resultId))
                .andExpect(jsonPath("$.evidenceStatus").value("attached"));

        assertThat(testReports(taskId)).hasSize(1);
        assertThat(evidence(taskId).testResults()).hasSize(2);
        assertThat(eventTypes(resultId)).containsExactlyInAnyOrder(
                "received", "document_attached", "evidence_updated", "duplicate_received");
    }

    @Test
    void sameReportForTwoResults_isStoredOnceAndReferencedByBoth() throws Exception {
        String report = pdfDocument("acceptance-report.pdf", pdf("combined acceptance report"));
        String first = json(submit(bodyFor(newExternalId(), "OTDR", report))).get("resultId").asText();
        String second = json(submit(bodyFor(newExternalId(), "OLTS", report))).get("resultId").asText();

        assertThat(testReports(taskId)).hasSize(1);
        String documentId = (String) testReports(taskId).getFirst().get("id");
        assertThat(resultRow(first)).containsEntry("document_status", "attached").containsEntry("document_id", documentId);
        assertThat(resultRow(second)).containsEntry("document_status", "reused").containsEntry("document_id", documentId);
        assertThat(eventTypes(second)).contains("document_reused");
        assertThat(evidence(taskId).testResults())
                .filteredOn(TestResult::isExternal)
                .allSatisfy(t -> assertThat(t.documentRef().documentId()).isEqualTo(documentId));
    }

    @Test
    void invalidDocument_resultIsRecordedWithoutDocumentAndRejectionAudited() throws Exception {
        String externalResultId = newExternalId();
        String resultId = json(submit(bodyFor(externalResultId, "OTDR", """
                        {"fileName": "otdr.pdf", "contentType": "application/pdf", "contentBase64": "%s"}
                        """.formatted(Base64.getEncoder().encodeToString("not a pdf".getBytes(StandardCharsets.UTF_8)))))
                        .andExpect(status().isAccepted())
                        .andExpect(jsonPath("$.evidenceStatus").value("attached")))
                .get("resultId")
                .asText();

        assertThat(testReports(taskId)).isEmpty();
        assertThat(resultRow(resultId))
                .containsEntry("evidence_status", "attached")
                .containsEntry("document_status", "rejected")
                .containsEntry("document_id", null);
        TestResult external = evidence(taskId).testResults().get(1);
        assertThat(external.isSameExternalResult(SOURCE, externalResultId)).isTrue();
        assertThat(external.documentRef()).isNull();
        assertThat(eventTypes(resultId)).contains("document_rejected", "evidence_updated");
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT details::text FROM external_test_result_events WHERE test_result_id = ? AND event_type = 'document_rejected'",
                        String.class,
                        resultId))
                .contains("content is not a PDF document");
    }

    @Test
    void documentStoreFailure_marksResultFailedLeavesEvidenceUntouchedAndResubmissionRecovers() throws Exception {
        doThrow(new IllegalStateException("Failed to store document locally")).when(documentStore).attach(any());
        String json = bodyFor(newExternalId(), "OTDR", pdfDocument("otdr.pdf", pdf("retry")));

        String resultId = json(submit(json)
                        .andExpect(status().isAccepted())
                        .andExpect(jsonPath("$.linkStatus").value("linked"))
                        .andExpect(jsonPath("$.evidenceStatus").value("failed")))
                .get("resultId")
                .asText();

        assertThat(resultRow(resultId))
                .containsEntry("evidence_status", "failed")
                .containsEntry("document_status", "failed")
                .containsEntry("document_id", null)
                .containsEntry("evidence_error", "IllegalStateException: Failed to store document locally");
        assertThat(testReports(taskId)).isEmpty();
        assertThat(evidence(taskId).testResults()).hasSize(1);
        assertTechnicianEvidenceIntact(taskId);
        assertThat(eventTypes(resultId)).containsExactlyInAnyOrder("received", "evidence_attach_failed");

        reset(documentStore);
        submit(json)
                .andExpect(jsonPath("$.linkStatus").value("duplicate"))
                .andExpect(jsonPath("$.evidenceStatus").value("attached"));

        assertThat(resultRow(resultId))
                .containsEntry("evidence_status", "attached")
                .containsEntry("document_status", "attached")
                .containsEntry("evidence_error", null);
        assertThat(testReports(taskId)).hasSize(1);
        assertThat(evidence(taskId).testResults()).hasSize(2);
        assertTechnicianEvidenceIntact(taskId);
    }

    @Test
    void pendingResult_isRecordedInEvidenceOnceTaskIsCreated() throws Exception {
        String pendingOrder = insertOrder();
        String externalResultId = newExternalId();
        String resultId = json(submit(body(externalResultId, pendingOrder, null, "OTDR", pdfDocument("otdr.pdf", pdf("pending"))))
                        .andExpect(jsonPath("$.linkStatus").value("pending_task"))
                        .andExpect(jsonPath("$.evidenceStatus").value("pending")))
                .get("resultId")
                .asText();

        String processInstanceId = IdGenerator.newId();
        jdbcTemplate.update(
                "INSERT INTO process_instances (id, tenant_id, process_id, order_id, created_at, updated_at)"
                        + " VALUES (?, 'default', 'fiber-install', ?, now(), now())",
                processInstanceId,
                pendingOrder);
        String newTask = processService
                .createTaskInstance(
                        new TaskInstanceCreate(
                                TASK_DEFINITION, processInstanceId, TASK_DEFINITION, "Fiber acceptance test",
                                "user_task", null, null, null, null, null, null),
                        "default")
                .id();

        assertThat(resultRow(resultId)).containsEntry("evidence_status", "attached").containsEntry("document_status", "attached");
        assertThat(testReports(newTask)).hasSize(1);
        assertThat(evidence(newTask).testResults())
                .singleElement()
                .satisfies(t -> assertThat(t.isSameExternalResult(SOURCE, externalResultId)).isTrue());
        assertThat(eventTypes(resultId)).contains("task_attached", "document_attached", "evidence_updated");
    }
}
