package com.wfm.integrated.integration.testresult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.process.service.ProcessService;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.TaskInstanceCreate;
import com.wfm.integrated.testsupport.PostgresIntegrationTest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Full context with security filters and PostgreSQL: API key, correlation id, persistence, duplicates. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = "wfm.integration.ingest.api-key=" + ExternalTestResultApiIntegrationTest.API_KEY)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ExternalTestResultApiIntegrationTest extends PostgresIntegrationTest {

    static final String API_KEY = "test-results-key";
    private static final String URL = "/integration/test-results";
    private static final String TASK_DEFINITION = "fiber_acceptance_test";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ProcessService processService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private String orderId;
    private String externalOrderId;
    private String taskId;

    @BeforeEach
    void createWorkOrderAndTask() {
        orderId = insertOrder();
        externalOrderId = "OSM-" + orderId;
        taskId = insertTask(orderId, TASK_DEFINITION, "assigned");
    }

    private String insertOrder() {
        String id = IdGenerator.newId();
        jdbcTemplate.update(
                "INSERT INTO orders (id, tenant_id, external_id, created_at, updated_at) VALUES (?, 'default', ?, now(), now())",
                id,
                "OSM-" + id);
        return id;
    }

    private String insertTask(String workOrderId, String taskDefinitionId, String status) {
        String id = IdGenerator.newId();
        jdbcTemplate.update(
                "INSERT INTO task_instances (id, tenant_id, order_id, task_definition_id, status, created_at, updated_at)"
                        + " VALUES (?, 'default', ?, ?, ?, now(), now())",
                id,
                workOrderId,
                taskDefinitionId,
                status);
        return id;
    }

    private String body(String externalResultId, String workOrderId, String taskRef, String testType, String status) {
        return """
                {
                  "externalResultId": "%s",
                  "sourceSystem": "Viavi-StrataSync",
                  "workOrderId": %s,
                  "taskId": %s,
                  "testType": "%s",
                  "status": "%s",
                  "measuredAt": "%s",
                  "results": [{"name": "rxPower", "value": -18.4, "unit": "dBm", "status": "passed"}],
                  "device": {"model": "OLP-87", "serialNumber": "V-1"},
                  "document": {"fileName": "report.pdf", "contentType": "application/pdf", "contentBase64": "JVBERi0x"},
                  "attributes": {"port": "PON-3"}
                }
                """.formatted(
                externalResultId,
                quoted(workOrderId),
                quoted(taskRef),
                testType,
                status,
                Instant.now().minus(5, ChronoUnit.MINUTES));
    }

    private String validBody(String externalResultId) {
        return body(externalResultId, orderId, taskId, "POWER_METER", "passed");
    }

    private static String quoted(String value) {
        return value == null ? "null" : "\"" + value + "\"";
    }

    private static String newExternalId() {
        return "IT-" + UUID.randomUUID();
    }

    private static MockHttpServletRequestBuilder authorized(MockHttpServletRequestBuilder builder) {
        return builder.header("X-API-Key", API_KEY);
    }

    private ResultActions submit(String json) throws Exception {
        return mockMvc.perform(authorized(post(URL)).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private JsonNode json(ResultActions actions) throws Exception {
        return objectMapper.readTree(actions.andReturn().getResponse().getContentAsString());
    }

    private long count(String sql, Object... args) {
        return jdbcTemplate.queryForObject(sql, Long.class, args);
    }

    @Test
    void submit_withoutApiKey_isUnauthorized() throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(validBody(newExternalId())))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void get_withWrongApiKey_isUnauthorized() throws Exception {
        mockMvc.perform(get(URL + "/" + IdGenerator.newId()).header("X-API-Key", "wrong"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get(URL).param("workOrderId", orderId)).andExpect(status().isUnauthorized());
    }

    @Test
    void submit_valid_persistsResultAndReceivedEventAndEchoesCorrelationId() throws Exception {
        String externalResultId = newExternalId();

        JsonNode ack = json(mockMvc.perform(authorized(post(URL))
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Correlation-Id", "it-corr-1")
                        .header("Idempotency-Key", "it-key-" + externalResultId)
                        .content(validBody(externalResultId)))
                .andExpect(status().isAccepted())
                .andExpect(header().string("X-Correlation-Id", "it-corr-1"))
                .andExpect(jsonPath("$.linkStatus").value("linked"))
                .andExpect(jsonPath("$.workOrderId").value(orderId))
                .andExpect(jsonPath("$.externalOrderId").value(externalOrderId))
                .andExpect(jsonPath("$.taskId").value(taskId))
                .andExpect(jsonPath("$.taskDefinitionId").value(TASK_DEFINITION))
                .andExpect(jsonPath("$.evidenceSlot").value("power_meter"))
                .andExpect(jsonPath("$.correlationId").value("it-corr-1")));

        String resultId = ack.get("resultId").asText();
        assertThat(jdbcTemplate.queryForMap(
                        "SELECT test_type, task_definition_id, evidence_slot, status, link_status, idempotency_key,"
                                + " correlation_id FROM external_test_results WHERE id = ?",
                        resultId))
                .containsEntry("test_type", "POWER_METER")
                .containsEntry("task_definition_id", TASK_DEFINITION)
                .containsEntry("evidence_slot", "power_meter")
                .containsEntry("status", "passed")
                .containsEntry("link_status", "linked")
                .containsEntry("idempotency_key", "it-key-" + externalResultId)
                .containsEntry("correlation_id", "it-corr-1");
        assertThat(count(
                        "SELECT count(*) FROM external_test_result_events WHERE test_result_id = ? AND event_type = 'received'",
                        resultId))
                .isEqualTo(1L);
    }

    private static String withoutTaskId(String externalResultId, String externalOrderRef, String testType) {
        return """
                {"externalResultId": "%s", "sourceSystem": "Viavi-StrataSync", "externalOrderId": "%s",
                 "testType": "%s", "status": "failed", "measuredAt": "%s"}
                """.formatted(externalResultId, externalOrderRef, testType, Instant.now().minusSeconds(60));
    }

    @Test
    void submit_viaExternalOrderIdWithoutTaskId_linksATaskOnTheWorkOrder() throws Exception {
        String otherTask = insertTask(orderId, "install_ont", "assigned");

        submit(withoutTaskId(newExternalId(), externalOrderId, "otdr"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.linkStatus").value("linked"))
                .andExpect(jsonPath("$.workOrderId").value(orderId))
                .andExpect(jsonPath("$.taskId").value(otherTask))
                .andExpect(jsonPath("$.evidenceSlot").value("otdr"));
    }

    @Test
    void submit_workOrderWithOnlyUnrelatedTask_linksThatTask() throws Exception {
        String otherOrder = insertOrder();
        String otherTask = insertTask(otherOrder, "install_ont", "assigned");

        String resultId = json(submit(withoutTaskId(newExternalId(), "OSM-" + otherOrder, "optical_power"))
                        .andExpect(status().isAccepted())
                        .andExpect(jsonPath("$.linkStatus").value("linked"))
                        .andExpect(jsonPath("$.workOrderId").value(otherOrder))
                        .andExpect(jsonPath("$.taskId").value(otherTask))
                        .andExpect(jsonPath("$.taskDefinitionId").value("install_ont"))
                        .andExpect(jsonPath("$.evidenceSlot").value("optical_power")))
                .get("resultId")
                .asText();

        assertThat(jdbcTemplate.queryForMap(
                        "SELECT task_id, task_definition_id, link_status FROM external_test_results WHERE id = ?",
                        resultId))
                .containsEntry("task_id", otherTask)
                .containsEntry("task_definition_id", "install_ont")
                .containsEntry("link_status", "linked");
    }

    @Test
    void submit_workOrderWithoutAnyTask_isPendingTask() throws Exception {
        String otherOrder = insertOrder();

        String resultId = json(submit(withoutTaskId(newExternalId(), "OSM-" + otherOrder, "optical_power"))
                        .andExpect(status().isAccepted())
                        .andExpect(jsonPath("$.linkStatus").value("pending_task"))
                        .andExpect(jsonPath("$.workOrderId").value(otherOrder))
                        .andExpect(jsonPath("$.taskId").doesNotExist())
                        .andExpect(jsonPath("$.evidenceSlot").value("optical_power")))
                .get("resultId")
                .asText();

        assertThat(jdbcTemplate.queryForMap(
                        "SELECT task_id, task_definition_id, link_status FROM external_test_results WHERE id = ?",
                        resultId))
                .containsEntry("task_id", null)
                .containsEntry("task_definition_id", null)
                .containsEntry("link_status", "pending_task");
    }

    @Test
    void submit_taskAlreadyCompleted_isLate() throws Exception {
        String completedOrder = insertOrder();
        String completedTask = insertTask(completedOrder, TASK_DEFINITION, "completed");

        submit(body(newExternalId(), completedOrder, completedTask, "OTDR", "passed"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.linkStatus").value("late"))
                .andExpect(jsonPath("$.taskId").value(completedTask));
        submit(withoutTaskId(newExternalId(), "OSM-" + completedOrder, "OTDR"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.linkStatus").value("late"))
                .andExpect(jsonPath("$.taskId").value(completedTask));
    }

    private String submitPendingFor(String workOrderId) throws Exception {
        return json(submit(withoutTaskId(newExternalId(), "OSM-" + workOrderId, "OTDR"))
                        .andExpect(jsonPath("$.linkStatus").value("pending_task")))
                .get("resultId")
                .asText();
    }

    private String createTaskViaProcessService(String workOrderId, String taskDefinitionId) {
        String processInstanceId = IdGenerator.newId();
        jdbcTemplate.update(
                "INSERT INTO process_instances (id, tenant_id, process_id, order_id, created_at, updated_at)"
                        + " VALUES (?, 'default', 'fiber-install', ?, now(), now())",
                processInstanceId,
                workOrderId);
        return processService
                .createTaskInstance(
                        new TaskInstanceCreate(
                                taskDefinitionId, processInstanceId, taskDefinitionId, "Fiber acceptance test",
                                "user_task", null, null, null, null, null, null),
                        "default")
                .id();
    }

    @Test
    void pendingResult_isAttachedWhenATaskIsCreated() throws Exception {
        String pendingOrder = insertOrder();
        String resultId = submitPendingFor(pendingOrder);
        String otherResultId = submitPendingFor(pendingOrder);

        String newTask = createTaskViaProcessService(pendingOrder, "install_ont");

        for (String id : new String[] {resultId, otherResultId}) {
            assertThat(jdbcTemplate.queryForMap(
                            "SELECT task_id, link_status, evidence_slot FROM external_test_results WHERE id = ?", id))
                    .containsEntry("task_id", newTask)
                    .containsEntry("link_status", "linked")
                    .containsEntry("evidence_slot", "otdr");
        }
        mockMvc.perform(authorized(get(URL + "/" + resultId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.taskId").value(newTask))
                .andExpect(jsonPath("$.linkStatus").value("linked"))
                .andExpect(jsonPath("$.evidenceStatus").value("attached"))
                .andExpect(jsonPath("$.history", hasSize(3)))
                .andExpect(jsonPath("$.history[1].eventType").value("task_attached"))
                .andExpect(jsonPath("$.history[1].details.taskId").value(newTask))
                .andExpect(jsonPath("$.history[1].details.previousLinkStatus").value("pending_task"))
                .andExpect(jsonPath("$.history[2].eventType").value("evidence_updated"));
    }

    @Test
    void pendingResult_taskCreatedInsideTransaction_isAttachedAfterCommit() throws Exception {
        String pendingOrder = insertOrder();
        String resultId = submitPendingFor(pendingOrder);

        String newTask = new TransactionTemplate(transactionManager).execute(status -> {
            String id = createTaskViaProcessService(pendingOrder, TASK_DEFINITION);
            assertThat(jdbcTemplate.queryForObject(
                            "SELECT link_status FROM external_test_results WHERE id = ?", String.class, resultId))
                    .isEqualTo("pending_task");
            return id;
        });

        assertThat(jdbcTemplate.queryForMap("SELECT task_id, link_status FROM external_test_results WHERE id = ?", resultId))
                .containsEntry("task_id", newTask)
                .containsEntry("link_status", "linked");
        assertThat(count(
                        "SELECT count(*) FROM external_test_result_events WHERE test_result_id = ? AND event_type = 'task_attached'",
                        resultId))
                .isEqualTo(1L);
    }

    @Test
    void attachedResult_resubmitted_isDuplicateOfLinkedOriginal() throws Exception {
        String pendingOrder = insertOrder();
        String externalResultId = newExternalId();
        String json = withoutTaskId(externalResultId, "OSM-" + pendingOrder, "OTDR");
        String resultId = json(submit(json).andExpect(jsonPath("$.linkStatus").value("pending_task")))
                .get("resultId")
                .asText();
        String newTask = createTaskViaProcessService(pendingOrder, TASK_DEFINITION);

        submit(json)
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.linkStatus").value("duplicate"))
                .andExpect(jsonPath("$.resultId").value(resultId))
                .andExpect(jsonPath("$.taskId").value(newTask));
    }

    @Test
    void submit_taskOfOtherDefinition_isAccepted() throws Exception {
        String otherTask = insertTask(orderId, "install_ont", "assigned");
        String externalResultId = newExternalId();

        submit(body(externalResultId, orderId, otherTask, "OTDR", "passed"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.linkStatus").value("linked"))
                .andExpect(jsonPath("$.taskId").value(otherTask))
                .andExpect(jsonPath("$.taskDefinitionId").value("install_ont"));

        assertThat(count("SELECT count(*) FROM external_test_results WHERE external_result_id = ?", externalResultId))
                .isEqualTo(1L);
    }

    @Test
    void submit_duplicate_returnsOriginalResultIdWithoutCreatingSecondRow() throws Exception {
        String externalResultId = newExternalId();
        String json = validBody(externalResultId);
        String resultId = json(submit(json).andExpect(status().isAccepted())).get("resultId").asText();

        mockMvc.perform(authorized(post(URL))
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Correlation-Id", "it-retry")
                        .content(json))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.linkStatus").value("duplicate"))
                .andExpect(jsonPath("$.resultId").value(resultId))
                .andExpect(jsonPath("$.idempotencyKey").value("Viavi-StrataSync:" + externalResultId))
                .andExpect(jsonPath("$.message").value("Duplicate submission; original acknowledgement returned"));

        assertThat(count("SELECT count(*) FROM external_test_results WHERE external_result_id = ?", externalResultId))
                .isEqualTo(1L);
        assertThat(count(
                        "SELECT count(*) FROM external_test_result_events WHERE test_result_id = ? AND event_type = 'duplicate_received' AND correlation_id = 'it-retry'",
                        resultId))
                .isEqualTo(1L);
    }

    @Test
    void submit_idempotencyKeyReusedForDifferentResult_isConflict() throws Exception {
        String key = "it-" + UUID.randomUUID();
        mockMvc.perform(authorized(post(URL))
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Idempotency-Key", key)
                        .content(validBody(newExternalId())))
                .andExpect(status().isAccepted());

        mockMvc.perform(authorized(post(URL))
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Idempotency-Key", key)
                        .content(validBody(newExternalId())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("about:blank#conflict"));
    }

    @Test
    void submit_unknownWorkOrder_isUnprocessableAndNothingIsStored() throws Exception {
        String externalResultId = newExternalId();
        String unknownOrder = IdGenerator.newId();

        mockMvc.perform(authorized(post(URL))
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Correlation-Id", "it-corr-404")
                        .content(body(externalResultId, unknownOrder, null, "OTDR", "passed")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.type").value("about:blank#unknown-work-order"))
                .andExpect(jsonPath("$.detail").value("Work order '%s' not found".formatted(unknownOrder)))
                .andExpect(jsonPath("$.correlationId").value("it-corr-404"));

        assertThat(count("SELECT count(*) FROM external_test_results WHERE external_result_id = ?", externalResultId))
                .isZero();
    }

    @Test
    void submit_unknownTask_isUnprocessable() throws Exception {
        submit(body(newExternalId(), orderId, IdGenerator.newId(), "OTDR", "passed"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.type").value("about:blank#unknown-task"));
    }

    @Test
    void submit_previouslyUnmappedTestType_isAccepted() throws Exception {
        submit(body(newExternalId(), orderId, taskId, "VOLTAGE", "passed"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.linkStatus").value("linked"));
    }

    @Test
    void submit_invalidStatus_returnsProblemDetailWithCorrelationId() throws Exception {
        mockMvc.perform(authorized(post(URL))
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Correlation-Id", "it-corr-2")
                        .content(body(newExternalId(), orderId, taskId, "OTDR", "unknown")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", hasItem("status: must be one of: passed, failed, error")))
                .andExpect(jsonPath("$.correlationId").value("it-corr-2"));
    }

    @Test
    void get_returnsStoredResultWithHistoryAndWithoutDocumentContent() throws Exception {
        String externalResultId = newExternalId();
        String json = validBody(externalResultId);
        String resultId = json(submit(json)).get("resultId").asText();
        submit(json).andExpect(jsonPath("$.linkStatus").value("duplicate"));

        mockMvc.perform(authorized(get(URL + "/" + resultId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resultId").value(resultId))
                .andExpect(jsonPath("$.externalResultId").value(externalResultId))
                .andExpect(jsonPath("$.testType").value("POWER_METER"))
                .andExpect(jsonPath("$.linkStatus").value("linked"))
                .andExpect(jsonPath("$.results[0].name").value("rxPower"))
                .andExpect(jsonPath("$.results[0].value").value(-18.4))
                .andExpect(jsonPath("$.device.serialNumber").value("V-1"))
                .andExpect(jsonPath("$.document.fileName").value("report.pdf"))
                .andExpect(jsonPath("$.document.contentBase64").doesNotExist())
                .andExpect(jsonPath("$.attributes.port").value("PON-3"))
                .andExpect(jsonPath("$.evidenceStatus").value("attached"))
                .andExpect(jsonPath("$.documentStatus").value("attached"))
                .andExpect(jsonPath("$.history", hasSize(4)))
                .andExpect(jsonPath("$.history[0].eventType").value("received"))
                .andExpect(jsonPath("$.history[1:3].eventType", containsInAnyOrder("document_attached", "evidence_updated")))
                .andExpect(jsonPath("$.history[3].eventType").value("duplicate_received"))
                .andExpect(jsonPath("$.history[3].linkStatus").value("duplicate"))
                .andExpect(jsonPath("$.history[3].details.matchesOriginal").value(true));
    }

    @Test
    void get_unknownResult_isNotFound() throws Exception {
        mockMvc.perform(authorized(get(URL + "/" + IdGenerator.newId())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.type").value("about:blank#not-found"));
    }

    @Test
    void list_byWorkOrderIdOrExternalOrderId_returnsResultsNewestFirst() throws Exception {
        String older = body(newExternalId(), orderId, taskId, "OTDR", "passed")
                .replaceFirst("\"measuredAt\": \"[^\"]+\"", "\"measuredAt\": \"" + Instant.now().minus(2, ChronoUnit.HOURS) + "\"");
        String olderId = json(submit(older)).get("resultId").asText();
        String newerId = json(submit(validBody(newExternalId()))).get("resultId").asText();

        mockMvc.perform(authorized(get(URL)).param("workOrderId", orderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].resultId").value(newerId))
                .andExpect(jsonPath("$[1].resultId").value(olderId))
                .andExpect(jsonPath("$[0].history").doesNotExist());
        mockMvc.perform(authorized(get(URL)).param("workOrderId", externalOrderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));
    }

    @Test
    void list_workOrderWithoutResults_returnsEmptyArray() throws Exception {
        mockMvc.perform(authorized(get(URL)).param("workOrderId", orderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void list_unknownWorkOrder_isNotFound() throws Exception {
        mockMvc.perform(authorized(get(URL)).param("workOrderId", IdGenerator.newId()))
                .andExpect(status().isNotFound());
    }

    @Test
    void list_missingWorkOrderId_isBadRequest() throws Exception {
        mockMvc.perform(authorized(get(URL)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", hasItem("workOrderId: is required")));
    }

    @Test
    void listByTask_requiresJwtAndReturnsLinkedResults() throws Exception {
        String resultId = json(submit(validBody(newExternalId()))).get("resultId").asText();

        mockMvc.perform(get("/task-instances/" + taskId + "/test-results")).andExpect(status().isUnauthorized());

        mockMvc.perform(get("/task-instances/" + taskId + "/test-results").header("Authorization", "Bearer " + login()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].resultId").value(resultId))
                .andExpect(jsonPath("$[0].taskId").value(taskId))
                .andExpect(jsonPath("$[0].results[0].name").value("rxPower"))
                .andExpect(jsonPath("$[0].device.model").value("OLP-87"))
                .andExpect(jsonPath("$[0].history").doesNotExist());
    }

    @Test
    void listByTask_taskWithoutResults_returnsEmptyArray() throws Exception {
        mockMvc.perform(get("/task-instances/" + taskId + "/test-results").header("Authorization", "Bearer " + login()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void listByTask_unknownTask_isNotFound() throws Exception {
        mockMvc.perform(get("/task-instances/" + IdGenerator.newId() + "/test-results")
                        .header("Authorization", "Bearer " + login()))
                .andExpect(status().isNotFound());
    }

    @Test
    void latestByTask_requiresJwtAndReturnsNewestLinkedResult() throws Exception {
        String older = body(newExternalId(), orderId, taskId, "OTDR", "passed")
                .replaceFirst(
                        "\"measuredAt\": \"[^\"]+\"",
                        "\"measuredAt\": \"" + Instant.now().minus(2, ChronoUnit.HOURS) + "\"");
        submit(older).andExpect(status().isAccepted());
        String newerId = json(submit(validBody(newExternalId()))).get("resultId").asText();

        mockMvc.perform(get("/task-instances/" + taskId + "/test-results/latest"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/task-instances/" + taskId + "/test-results/latest")
                        .header("Authorization", "Bearer " + login()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resultId").value(newerId))
                .andExpect(jsonPath("$.taskId").value(taskId))
                .andExpect(jsonPath("$.results[0].name").value("rxPower"))
                .andExpect(jsonPath("$.device.model").value("OLP-87"))
                .andExpect(jsonPath("$.history").doesNotExist());
    }

    @Test
    void latestByTask_taskWithoutResults_isNotFound() throws Exception {
        mockMvc.perform(get("/task-instances/" + taskId + "/test-results/latest")
                        .header("Authorization", "Bearer " + login()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("No test result found for task: " + taskId));
    }

    @Test
    void latestByTask_unknownTask_isNotFound() throws Exception {
        mockMvc.perform(get("/task-instances/" + IdGenerator.newId() + "/test-results/latest")
                        .header("Authorization", "Bearer " + login()))
                .andExpect(status().isNotFound());
    }

    private String login() throws Exception {
        String json = mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"Admin@2026!\"}"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return objectMapper.readTree(json).path("access_token").asText();
    }
}
