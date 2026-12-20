package com.wfm.integrated.integration.testresult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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

/** Spiff is pointed at a closed port in the test profile, so correlate fails and the result is retained. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = "wfm.integration.ingest.api-key=" + ExternalTestResultBpmnEngineFailureIntegrationTest.API_KEY)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ExternalTestResultBpmnEngineFailureIntegrationTest extends PostgresIntegrationTest {

    static final String API_KEY = "test-results-bpmn-fail-key";

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private ObjectMapper objectMapper;

    @Test
    void engineFailure_keepsResultAndRecordsFailedSignal() throws Exception {
        String orderId = IdGenerator.newId();
        jdbcTemplate.update(
                "INSERT INTO orders (id, tenant_id, external_id, created_at, updated_at) VALUES (?, 'default', ?, now(), now())",
                orderId,
                "OSM-" + orderId);
        String processId = IdGenerator.newId();
        Map<String, Object> wait = Map.of(
                "messageName", ExternalTestResultBpmn.MESSAGE_NAME,
                "catchEventId", ExternalTestResultBpmn.CATCH_EVENT_ID);
        Map<String, Object> execution = new LinkedHashMap<>();
        execution.put(ExternalTestResultBpmn.WAIT_KEY, wait);
        execution.put(
                ProcessOrchestrationSettings.EXECUTION_KEY,
                Map.of("taskMaterialization", "on_activation", "evaluateGatewayConditions", true));
        jdbcTemplate.update(
                "INSERT INTO process_instances (id, tenant_id, process_id, order_id, status, input_data, execution_data,"
                        + " created_at, updated_at) VALUES (?, 'default', 'fsm_activity_routed', ?, 'in_progress',"
                        + " '{}'::jsonb, ?::jsonb, now(), now())",
                processId,
                orderId,
                objectMapper.writeValueAsString(execution));
        String taskId = IdGenerator.newId();
        jdbcTemplate.update(
                "INSERT INTO task_instances (id, tenant_id, order_id, process_instance_id, task_definition_id,"
                        + " bpmn_task_id, status, created_at, updated_at)"
                        + " VALUES (?, 'default', ?, ?, 'fiber_acceptance_test', 'fiber_acceptance_test', 'assigned',"
                        + " now(), now())",
                taskId,
                orderId,
                processId);

        String externalResultId = "IT-" + UUID.randomUUID();
        String body = """
                {
                  "externalResultId": "%s",
                  "sourceSystem": "EXFO-TestCloud",
                  "workOrderId": "%s",
                  "taskId": "%s",
                  "testType": "OTDR",
                  "status": "passed",
                  "measuredAt": "%s"
                }
                """
                .formatted(externalResultId, orderId, taskId, Instant.now().minus(5, ChronoUnit.MINUTES));

        String resultId = objectMapper
                .readTree(mockMvc.perform(post("/integration/test-results")
                                .header("X-API-Key", API_KEY)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                        .andExpect(status().isAccepted())
                        .andReturn()
                        .getResponse()
                        .getContentAsString())
                .get("resultId")
                .asText();

        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM external_test_results WHERE id = ?", Long.class, resultId))
                .isEqualTo(1L);
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM external_test_result_events WHERE test_result_id = ?"
                                + " AND event_type = 'bpmn_signal_failed'",
                        Long.class,
                        resultId))
                .isEqualTo(1L);
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT status FROM task_instances WHERE id = ?", String.class, taskId))
                .isEqualTo("assigned");
    }
}
