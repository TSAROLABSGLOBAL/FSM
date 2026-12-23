package com.wfm.integrated.process.closure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.process.service.ProcessService;
import com.wfm.integrated.testsupport.PostgresIntegrationTest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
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
            "wfm.integration.ingest.api-key=" + ClosureExternalResultIntegrationTest.API_KEY,
            "wfm.integration.bpmn.engine-type=embedded",
            "wfm.fsm.closure.enabled=true",
            "wfm.fsm.closure.require-evidence=false",
            "wfm.fsm.closure.require-audit-clearance=false",
            "wfm.fsm.closure.require-inventory-sync=false",
            "wfm.fsm.closure.require-external-results=true"
        })
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ClosureExternalResultIntegrationTest extends PostgresIntegrationTest {

    static final String API_KEY = "closure-external-results-key";
    private static final String RESULTS_URL = "/integration/test-results";
    private static final List<String> REQUIRED_TEST_TYPES =
            List.of("OTDR", "OLTS", "POWER_METER", "FIBER_INSPECTION", "SPEED_TEST");

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private ProcessService processService;
    @Autowired private ClosurePolicy closurePolicy;

    private String orderId;
    private String processId;
    private String taskId;

    @BeforeEach
    void setUpAcceptanceTask() {
        orderId = insertOrder();
        processId = insertProcess(orderId);
        taskId = insertTask(orderId, processId);
    }

    @Test
    void passedResults_allowAcceptanceAndWorkOrderClose() throws Exception {
        submitAll("passed", Instant.now().minus(5, ChronoUnit.MINUTES));

        processService.completeTask(taskId, "default", Map.of(), "accepted");

        assertThat(taskStatus(taskId)).isEqualTo("completed");
        assertThat(orderStatus(orderId)).isEqualTo("completed");
        assertThat(auditCount(taskId, "closure_validation")).isGreaterThanOrEqualTo(1);
        assertThat(auditCount(taskId, "closure_blocked")).isZero();
    }

    @Test
    void missingResults_blockAcceptanceCloseWithMessage() {
        assertThatThrownBy(() -> processService.completeTask(taskId, "default", Map.of(), null))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("EXTERNAL_RESULT_MISSING")
                .hasMessageContaining(orderId)
                .hasMessageContaining(taskId);

        assertThat(taskStatus(taskId)).isNotEqualTo("completed");
        assertThat(taskPhase(taskId)).isEqualTo("exception");
        assertThat(closureHoldCodes(taskId)).contains("EXTERNAL_RESULT_MISSING");
        assertThat(orderStatus(orderId)).isNotEqualTo("completed");
        assertThat(auditCount(taskId, "closure_blocked")).isGreaterThanOrEqualTo(1);
    }

    @Test
    void failedResult_blocksAcceptanceClose() throws Exception {
        submitAll("passed", Instant.now().minus(20, ChronoUnit.MINUTES));
        submit("OTDR", "failed", Instant.now().minus(2, ChronoUnit.MINUTES));

        assertThatThrownBy(() -> processService.completeTask(taskId, "default", Map.of(), null))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("EXTERNAL_RESULT_FAILED")
                .hasMessageContaining("OTDR");

        assertThat(taskStatus(taskId)).isNotEqualTo("completed");
        assertThat(closureHoldCodes(taskId)).contains("EXTERNAL_RESULT_FAILED");
        assertThat(auditCount(taskId, "closure_blocked")).isGreaterThanOrEqualTo(1);
    }

    @Test
    void errorResult_blocksUntilResolved() throws Exception {
        submitAll("passed", Instant.now().minus(20, ChronoUnit.MINUTES));
        submit("OLTS", "error", Instant.now().minus(2, ChronoUnit.MINUTES));

        assertThatThrownBy(() -> processService.completeTask(taskId, "default", Map.of(), null))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("EXTERNAL_RESULT_FAILED")
                .hasMessageContaining("error")
                .hasMessageContaining("resolved");

        assertThat(taskStatus(taskId)).isNotEqualTo("completed");
        assertThat(orderStatus(orderId)).isNotEqualTo("completed");
    }

    @Test
    void missingResults_httpCompleteReturnsConflict() throws Exception {
        String token = login();
        mockMvc.perform(
                        post("/task-instances/" + taskId + "/complete")
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("EXTERNAL_RESULT_MISSING")));
    }

    @Test
    void workOrderClose_blockedWhenResultsMissing() {
        assertThat(closurePolicy.allowsWorkOrderClose(orderId, List.of(loadTask()))).isFalse();
        assertThat(orderStatus(orderId)).isNotEqualTo("completed");
    }

    private void submitAll(String status, Instant measuredAt) throws Exception {
        for (String testType : REQUIRED_TEST_TYPES) {
            submit(testType, status, measuredAt);
        }
    }

    private void submit(String testType, String status, Instant measuredAt) throws Exception {
        String body =
                """
                {
                  "externalResultId": "%s",
                  "sourceSystem": "EXFO-TestCloud",
                  "workOrderId": "%s",
                  "taskId": "%s",
                  "testType": "%s",
                  "status": "%s",
                  "measuredAt": "%s"
                }
                """
                        .formatted(
                                "IT-" + UUID.randomUUID(),
                                orderId,
                                taskId,
                                testType,
                                status,
                                measuredAt);
        mockMvc.perform(
                        post(RESULTS_URL)
                                .header("X-API-Key", API_KEY)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.linkStatus").value("linked"));
    }

    private String login() throws Exception {
        String json =
                mockMvc.perform(
                                post("/auth/login")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content("{\"username\":\"admin\",\"password\":\"Admin@2026!\"}"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        return objectMapper.readTree(json).path("access_token").asText();
    }

    private String insertOrder() {
        String id = IdGenerator.newId();
        jdbcTemplate.update(
                "INSERT INTO orders (id, tenant_id, external_id, status, created_at, updated_at)"
                        + " VALUES (?, 'default', ?, 'in_progress', now(), now())",
                id,
                "OSM-" + id);
        return id;
    }

    private String insertProcess(String workOrderId) {
        String id = IdGenerator.newId();
        jdbcTemplate.update(
                "INSERT INTO process_instances (id, tenant_id, process_id, order_id, status, created_at, updated_at)"
                        + " VALUES (?, 'default', 'closure_external_results', ?, 'in_progress', now(), now())",
                id,
                workOrderId);
        return id;
    }

    private String insertTask(String workOrderId, String processInstanceId) {
        String id = IdGenerator.newId();
        jdbcTemplate.update(
                "INSERT INTO task_instances (id, tenant_id, order_id, process_instance_id, task_definition_id,"
                        + " bpmn_task_id, name, task_type, status, created_at, updated_at)"
                        + " VALUES (?, 'default', ?, ?, 'fiber_acceptance_test', 'fiber_acceptance_test',"
                        + " 'Fiber acceptance test', 'user_task', 'in_progress', now(), now())",
                id,
                workOrderId,
                processInstanceId);
        return id;
    }

    private com.wfm.integrated.process.domain.TaskInstanceDocument loadTask() {
        com.wfm.integrated.process.domain.TaskInstanceDocument task =
                new com.wfm.integrated.process.domain.TaskInstanceDocument();
        task.setId(taskId);
        task.setTenantId("default");
        task.setOrderId(orderId);
        task.setTaskDefinitionId("fiber_acceptance_test");
        task.setStatus("in_progress");
        return task;
    }

    private String taskStatus(String id) {
        return jdbcTemplate.queryForObject("SELECT status FROM task_instances WHERE id = ?", String.class, id);
    }

    private String taskPhase(String id) {
        return jdbcTemplate.queryForObject(
                "SELECT operational_phase FROM task_instances WHERE id = ?", String.class, id);
    }

    private String orderStatus(String id) {
        return jdbcTemplate.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, id);
    }

    private String closureHoldCodes(String id) {
        return jdbcTemplate.queryForObject(
                "SELECT output_data -> 'closure_hold' ->> 'reason_codes' FROM task_instances WHERE id = ?",
                String.class,
                id);
    }

    private long auditCount(String id, String eventType) {
        Long count =
                jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM closure_audit_events WHERE task_id = ? AND event_type = ?",
                        Long.class,
                        id,
                        eventType);
        return count != null ? count : 0;
    }
}
