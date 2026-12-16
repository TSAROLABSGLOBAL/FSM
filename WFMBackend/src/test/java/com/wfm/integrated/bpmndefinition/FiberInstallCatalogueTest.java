package com.wfm.integrated.bpmndefinition;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

class FiberInstallCatalogueTest {

    private final BpmnXmlParser parser = new BpmnXmlParser();

    @Test
    void fullProcess_parsesServiceTopicsAndGateways() throws Exception {
        String xml = read("bpmn/fiber-install-full.bpmn");
        List<Map<String, Object>> tasks = parser.parseTasks(xml);
        assertThat(tasks).extracting(t -> t.get("bpmn_task_id"))
                .contains(
                        "auto_assign",
                        "install_ont",
                        "activate_service",
                        "vision_gate",
                        "evidence_audit",
                        "manual_audit",
                        "inventory_sync",
                        "closure_check",
                        "crm_callback");
        assertThat(tasks.stream().filter(t -> "auto_assign".equals(t.get("bpmn_task_id"))).findFirst())
                .get()
                .satisfies(t -> assertThat(t.get("implementation")).isEqualTo("wfm.autoAssign"));

        Map<String, String> props = parser.parseProcessProperties(xml);
        assertThat(props.get("wfm.taskMaterialization")).isEqualTo("on_activation");
        assertThat(props.get("wfm.evaluateGatewayConditions")).isEqualTo("true");

        BpmnProcessGraph graph = parser.parseGraph(xml);
        List<Map<String, Object>> afterField =
                graph.nextTasksAfter(
                        "activate_service",
                        Map.of(
                                "auditRequired",
                                true,
                                "evaluate_gateway_conditions",
                                true),
                        true,
                        true);
        assertThat(afterField.get(0).get("bpmn_task_id")).isEqualTo("vision_gate");

        List<Map<String, Object>> skipAudit =
                graph.nextTasksAfter(
                        "activate_service", Map.of("auditRequired", false), true, true);
        assertThat(skipAudit.get(0).get("bpmn_task_id")).isEqualTo("inventory_sync");

        List<Map<String, Object>> pass =
                graph.nextTasksAfter(
                        "evidence_audit",
                        Map.of("evidenceAuditDecision", "PASS"),
                        true,
                        true);
        assertThat(pass.get(0).get("bpmn_task_id")).isEqualTo("inventory_sync");

        List<Map<String, Object>> fail =
                graph.nextTasksAfter(
                        "evidence_audit",
                        Map.of("evidenceAuditDecision", "FAIL"),
                        true,
                        true);
        assertThat(fail.get(0).get("bpmn_task_id")).isEqualTo("manual_audit");
    }

    @Test
    void liteProcess_isFieldOnly() throws Exception {
        String xml = read("bpmn/fiber-install-lite.bpmn");
        List<Map<String, Object>> tasks = parser.parseTasks(xml);
        assertThat(tasks).extracting(t -> t.get("bpmn_task_id"))
                .containsExactly("install_ont", "customer_signoff");
        assertThat(parser.parseProcessProperties(xml).get("wfm.vision")).isEqualTo("false");
    }

    private static String read(String path) throws Exception {
        return new String(new ClassPathResource(path).getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    }
}
