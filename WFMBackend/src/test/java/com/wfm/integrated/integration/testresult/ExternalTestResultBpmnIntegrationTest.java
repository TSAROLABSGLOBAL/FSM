package com.wfm.integrated.integration.testresult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.process.orchestration.ProcessOrchestrationSettings;
import com.wfm.integrated.testsupport.PostgresIntegrationTest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;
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

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(
        properties = {
            "wfm.integration.ingest.api-key=" + ExternalTestResultBpmnIntegrationTest.API_KEY,
            "wfm.integration.bpmn.engine-type=embedded"
        })
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ExternalTestResultBpmnIntegrationTest extends PostgresIntegrationTest {

    static final String API_KEY = "test-results-bpmn-key";
    private static final String URL = "/integration/test-results";

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private com.wfm.integrated.process.service.ProcessService processService;

    private String orderId;
    private String processId;
    private String taskId;

    @BeforeEach
    void setUpWaitingAcceptance() throws Exception {
        orderId = insertOrder();
        processId = insertWaitingProcess(orderId);
        taskId = insertTask(orderId, processId, "fiber_acceptance_test", "assigned");
    }

    @Test
    void passedResult_signalsCatchAndLeavesAcceptanceTaskOpen() throws Exception {
        String resultId = submit("passed");

        assertThat(eventTypes(resultId)).contains("bpmn_signal_attempted", "bpmn_signal_succeeded");
        assertThat(taskStatus(taskId)).isEqualTo("assigned");
        assertThat(processService.isWaitingForExternalTestResult(processId)).isFalse();
        assertThat(processInput(processId))
                .containsEntry("externalResultStatus", "passed")
                .containsEntry("externalResultSlot", "otdr");
    }

    @Test
    void failedResult_routesToRetestWithoutCompletingAcceptance() throws Exception {
        String resultId = submit("failed");

        assertThat(eventTypes(resultId)).contains("bpmn_signal_succeeded");
        assertThat(taskStatus(taskId)).isEqualTo("cancelled");
        assertThat(openTaskDefinition(processId)).isEqualTo("fiber_acceptance_retest");
    }

    @Test
    void errorResult_routesToManualAudit() throws Exception {
        String resultId = submit("error");

        assertThat(eventTypes(resultId)).contains("bpmn_signal_succeeded");
        assertThat(taskStatus(taskId)).isEqualTo("cancelled");
        assertThat(openTaskDefinition(processId)).isEqualTo("manual_audit");
    }

    @Test
    void pendingResult_signalsWhenAcceptanceTaskBecomesAvailable() throws Exception {
        String pendingOrder = insertOrder();
        String pendingProcess = insertWaitingProcess(pendingOrder);
        String externalResultId = "IT-" + UUID.randomUUID();
        String body = body(externalResultId, pendingOrder, null, "OTDR", "passed");
        String resultId = objectMapper
                .readTree(mockMvc.perform(post(URL)
                                .header("X-API-Key", API_KEY)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                        .andExpect(status().isAccepted())
                        .andExpect(jsonPath("$.linkStatus").value("pending_task"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString())
                .get("resultId")
                .asText();

        String created = processService
                .createTaskInstance(
                        new com.wfm.integrated.process.web.dto.ProcessWebDtos.TaskInstanceCreate(
                                "fiber_acceptance_test",
                                pendingProcess,
                                "fiber_acceptance_test",
                                "Fiber acceptance test",
                                "user_task",
                                null,
                                null,
                                null,
                                null,
                                null,
                                null),
                        "default")
                .id();

        assertThat(jdbcTemplate.queryForObject(
                        "SELECT link_status FROM external_test_results WHERE id = ?", String.class, resultId))
                .isEqualTo("linked");
        assertThat(eventTypes(resultId)).contains("task_attached", "bpmn_signal_succeeded");
        assertThat(taskStatus(created)).isNotEqualTo("completed");
    }

    @Test
    void duplicateSubmission_doesNotSignalTwice() throws Exception {
        String externalResultId = "IT-" + UUID.randomUUID();
        String json = body(externalResultId, orderId, taskId, "OTDR", "passed");
        String resultId = submitJson(json);
        submitJson(json);

        assertThat(countEvents(resultId, "bpmn_signal_succeeded")).isEqualTo(1L);
        assertThat(countEvents(resultId, "duplicate_received")).isEqualTo(1L);
    }

    @Test
    void closedTask_doesNotSignalBpmn() throws Exception {
        jdbcTemplate.update("UPDATE task_instances SET status = 'completed' WHERE id = ?", taskId);
        String resultId = submit("passed");

        assertThat(jdbcTemplate.queryForObject(
                        "SELECT link_status FROM external_test_results WHERE id = ?", String.class, resultId))
                .isEqualTo("late");
        assertThat(countEvents(resultId, "bpmn_signal_succeeded")).isZero();
        assertThat(processService.isWaitingForExternalTestResult(processId)).isTrue();
        assertThat(taskStatus(taskId)).isEqualTo("completed");
    }

    private String submit(String status) throws Exception {
        return submitJson(body("IT-" + UUID.randomUUID(), orderId, taskId, "OTDR", status));
    }

    private String submitJson(String json) throws Exception {
        return objectMapper
                .readTree(mockMvc.perform(post(URL)
                                .header("X-API-Key", API_KEY)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json))
                        .andExpect(status().isAccepted())
                        .andReturn()
                        .getResponse()
                        .getContentAsString())
                .get("resultId")
                .asText();
    }

    private String insertOrder() {
        String id = IdGenerator.newId();
        jdbcTemplate.update(
                "INSERT INTO orders (id, tenant_id, external_id, created_at, updated_at) VALUES (?, 'default', ?, now(), now())",
                id,
                "OSM-" + id);
        return id;
    }

    private String insertWaitingProcess(String workOrderId) throws Exception {
        String id = IdGenerator.newId();
        Map<String, Object> wait = new LinkedHashMap<>();
        wait.put("messageName", ExternalTestResultBpmn.MESSAGE_NAME);
        wait.put("catchEventId", ExternalTestResultBpmn.CATCH_EVENT_ID);
        Map<String, Object> execution = new LinkedHashMap<>();
        execution.put(ExternalTestResultBpmn.WAIT_KEY, wait);
        execution.put(
                ProcessOrchestrationSettings.EXECUTION_KEY,
                Map.of(
                        "taskMaterialization", "on_activation",
                        "evaluateGatewayConditions", true));
        Map<String, Object> input = new LinkedHashMap<>();
        input.put("evaluate_gateway_conditions", true);
        jdbcTemplate.update(
                "INSERT INTO process_instances (id, tenant_id, process_id, order_id, status, input_data, execution_data,"
                        + " created_at, updated_at) VALUES (?, 'default', 'fsm_activity_routed', ?, 'in_progress',"
                        + " ?::jsonb, ?::jsonb, now(), now())",
                id,
                workOrderId,
                objectMapper.writeValueAsString(input),
                objectMapper.writeValueAsString(execution));
        return id;
    }

    private String insertTask(String workOrderId, String processInstanceId, String definition, String status) {
        String id = IdGenerator.newId();
        jdbcTemplate.update(
                "INSERT INTO task_instances (id, tenant_id, order_id, process_instance_id, task_definition_id,"
                        + " bpmn_task_id, status, created_at, updated_at)"
                        + " VALUES (?, 'default', ?, ?, ?, ?, ?, now(), now())",
                id,
                workOrderId,
                processInstanceId,
                definition,
                definition,
                status);
        return id;
    }

    private String body(String externalResultId, String workOrderId, String taskRef, String testType, String status) {
        return """
                {
                  "externalResultId": "%s",
                  "sourceSystem": "EXFO-TestCloud",
                  "workOrderId": "%s",
                  "taskId": %s,
                  "testType": "%s",
                  "status": "%s",
                  "measuredAt": "%s"
                }
                """
                .formatted(
                        externalResultId,
                        workOrderId,
                        taskRef == null ? "null" : "\"" + taskRef + "\"",
                        testType,
                        status,
                        Instant.now().minus(5, ChronoUnit.MINUTES));
    }

    private java.util.List<String> eventTypes(String resultId) {
        return jdbcTemplate.query(
                "SELECT event_type FROM external_test_result_events WHERE test_result_id = ? ORDER BY created_at, event_type",
                (rs, row) -> rs.getString(1),
                resultId);
    }

    private long countEvents(String resultId, String eventType) {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM external_test_result_events WHERE test_result_id = ? AND event_type = ?",
                Long.class,
                resultId,
                eventType);
    }

    private String taskStatus(String id) {
        return jdbcTemplate.queryForObject("SELECT status FROM task_instances WHERE id = ?", String.class, id);
    }

    private String openTaskDefinition(String processInstanceId) {
        return jdbcTemplate.queryForObject(
                "SELECT task_definition_id FROM task_instances WHERE process_instance_id = ?"
                        + " AND status NOT IN ('completed','cancelled','failed','closed','waived')"
                        + " ORDER BY created_at DESC LIMIT 1",
                String.class,
                processInstanceId);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> processInput(String processInstanceId) throws Exception {
        String json = jdbcTemplate.queryForObject(
                "SELECT input_data::text FROM process_instances WHERE id = ?", String.class, processInstanceId);
        return objectMapper.readValue(json, Map.class);
    }
}
