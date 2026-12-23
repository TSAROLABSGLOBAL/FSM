package com.wfm.integrated.process.closure;

import static org.assertj.core.api.Assertions.assertThat;

import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.process.service.ProcessService;
import com.wfm.integrated.testsupport.PostgresIntegrationTest;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

/** When {@code require-external-results=false}, acceptance close keeps the previous behaviour. */
@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(
        properties = {
            "wfm.integration.bpmn.engine-type=embedded",
            "wfm.fsm.closure.enabled=true",
            "wfm.fsm.closure.require-evidence=false",
            "wfm.fsm.closure.require-audit-clearance=false",
            "wfm.fsm.closure.require-inventory-sync=false",
            "wfm.fsm.closure.require-external-results=false"
        })
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ClosureExternalResultOptionalIntegrationTest extends PostgresIntegrationTest {

    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private ProcessService processService;

    @Test
    void optionalExternalResults_allowCloseWithoutSubmittedResults() {
        String orderId = insertOrder();
        String processId = insertProcess(orderId);
        String taskId = insertTask(orderId, processId);

        processService.completeTask(taskId, "default", Map.of(), "done");

        assertThat(jdbcTemplate.queryForObject(
                        "SELECT status FROM task_instances WHERE id = ?", String.class, taskId))
                .isEqualTo("completed");
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT status FROM orders WHERE id = ?", String.class, orderId))
                .isEqualTo("completed");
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
}
