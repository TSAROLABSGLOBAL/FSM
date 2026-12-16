package com.wfm.integrated.bpmn.worker;

import static org.assertj.core.api.Assertions.assertThat;

import com.wfm.integrated.bpmn.EmbeddedBpmnEngineClient;
import com.wfm.integrated.bpmn.dto.BpmnAdvanceResponse;
import com.wfm.integrated.bpmn.dto.BpmnStartRequest;
import com.wfm.integrated.bpmndefinition.BpmnXmlParser;
import com.wfm.integrated.process.domain.ProcessInstanceDocument;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

/**
 * Track B spine: catalogue XML → embedded token → service-task drain → field user task,
 * then audit PASS skips manual audit.
 */
class BpmnOrchestrationFlowTest {

    @Test
    void fullCatalogue_startDrainsAssignThenFieldCompleteTakesPassBranch() throws Exception {
        String xml =
                new String(
                        new ClassPathResource("bpmn/fiber-install-full.bpmn").getInputStream().readAllBytes(),
                        StandardCharsets.UTF_8);
        EmbeddedBpmnEngineClient engine = new EmbeddedBpmnEngineClient(new BpmnXmlParser(), null);
        BpmnServiceTaskHandler assign =
                handler("wfm.autoassign", Map.of("auto_assign", true));
        BpmnServiceTaskHandler vision = handler("wfm.vision", Map.of("vision_ok", true));
        BpmnServiceTaskHandler audit =
                handler("wfm.evidenceaudit", Map.of("evidenceAuditDecision", "PASS"));
        BpmnServiceTaskHandler inventory = handler("wfm.inventory", Map.of("inventory_sync_skipped", true));
        BpmnServiceTaskHandler closure = handler("wfm.closure", Map.of("closure_ok", true));
        BpmnServiceTaskHandler crm = handler("wfm.crm", Map.of("crm_callback", "completed"));
        BpmnServiceTaskDispatcher dispatcher =
                new BpmnServiceTaskDispatcher(
                        List.of(assign, vision, audit, inventory, closure, crm), engine);

        ProcessInstanceDocument process = new ProcessInstanceDocument();
        process.setId("proc-full");
        process.setProcessId("fiber_install_full");
        process.setOrderId("ord-full");

        Map<String, Object> startVars = new LinkedHashMap<>();
        startVars.put("bpmn_xml", xml);
        startVars.put("evaluate_gateway_conditions", true);
        startVars.put("auditRequired", true);

        var started =
                engine.startProcess(
                        "fiber_install_full", new BpmnStartRequest("proc-full", startVars, "default"));
        assertThat(started.tasks().get(0).get("bpmn_task_id")).isEqualTo("auto_assign");

        BpmnAdvanceResponse afterAssign =
                dispatcher.drainServiceTasks(process, null, "default", started.tasks(), startVars);
        assertThat(afterAssign.tasks()).hasSize(1);
        assertThat(afterAssign.tasks().get(0).get("bpmn_task_id")).isEqualTo("install_ont");

        engine.completeTask(
                "install_ont",
                new com.wfm.integrated.bpmn.dto.BpmnTaskCompleteRequest(
                        "proc-full", Map.copyOf(startVars), "default", "fiber_install_full"));
        BpmnAdvanceResponse afterActivate =
                engine.completeTask(
                        "activate_service",
                        new com.wfm.integrated.bpmn.dto.BpmnTaskCompleteRequest(
                                "proc-full", Map.copyOf(startVars), "default", "fiber_install_full"));
        assertThat(afterActivate.tasks().get(0).get("bpmn_task_id")).isEqualTo("vision_gate");

        Map<String, Object> afterField = new LinkedHashMap<>(startVars);
        afterField.put("evidenceAuditDecision", "PASS");
        BpmnAdvanceResponse afterAuditPath =
                dispatcher.drainServiceTasks(
                        process, null, "default", afterActivate.tasks(), afterField);
        assertThat(afterAuditPath.tasks()).isEmpty();
        assertThat(afterAuditPath.processCompleted()).isTrue();
        assertThat(afterAuditPath.variables()).containsEntry("crm_callback", "completed");
        assertThat(afterAuditPath.variables()).containsEntry("evidenceAuditDecision", "PASS");
    }

    @Test
    void equipmentReplacement_startDrainsAssignThenFieldSequenceThenClose() throws Exception {
        String xml =
                new String(
                        new ClassPathResource("bpmn/fiber-equipment-replacement.bpmn")
                                .getInputStream()
                                .readAllBytes(),
                        StandardCharsets.UTF_8);
        EmbeddedBpmnEngineClient engine = new EmbeddedBpmnEngineClient(new BpmnXmlParser(), null);
        BpmnServiceTaskHandler assign =
                handler("wfm.autoassign", Map.of("auto_assign", true));
        BpmnServiceTaskHandler vision = handler("wfm.vision", Map.of("vision_ok", true));
        BpmnServiceTaskHandler audit =
                handler("wfm.evidenceaudit", Map.of("evidenceAuditDecision", "PASS"));
        BpmnServiceTaskHandler inventory = handler("wfm.inventory", Map.of("inventory_sync_skipped", true));
        BpmnServiceTaskHandler closure = handler("wfm.closure", Map.of("closure_ok", true));
        BpmnServiceTaskHandler crm = handler("wfm.crm", Map.of("crm_callback", "completed"));
        BpmnServiceTaskDispatcher dispatcher =
                new BpmnServiceTaskDispatcher(
                        List.of(assign, vision, audit, inventory, closure, crm), engine);

        ProcessInstanceDocument process = new ProcessInstanceDocument();
        process.setId("proc-replace");
        process.setProcessId("fiber_equipment_replacement");
        process.setOrderId("ord-replace");

        Map<String, Object> startVars = new LinkedHashMap<>();
        startVars.put("bpmn_xml", xml);
        startVars.put("evaluate_gateway_conditions", true);
        startVars.put("auditRequired", true);

        var started =
                engine.startProcess(
                        "fiber_equipment_replacement",
                        new BpmnStartRequest("proc-replace", startVars, "default"));
        assertThat(started.tasks().get(0).get("bpmn_task_id")).isEqualTo("auto_assign");

        BpmnAdvanceResponse afterAssign =
                dispatcher.drainServiceTasks(process, null, "default", started.tasks(), startVars);
        assertThat(afterAssign.tasks()).hasSize(1);
        assertThat(afterAssign.tasks().get(0).get("bpmn_task_id")).isEqualTo("verify_equipment");

        // Default gateway path (no repairPossible) → replacement
        String[] fieldTasks = {
            "verify_equipment",
            "fault_diagnosis",
            "reserve_replacement",
            "replace_equipment",
            "test_service",
            "capture_evidence"
        };
        BpmnAdvanceResponse afterField = null;
        for (String taskId : fieldTasks) {
            afterField =
                    engine.completeTask(
                            taskId,
                            new com.wfm.integrated.bpmn.dto.BpmnTaskCompleteRequest(
                                    "proc-replace",
                                    Map.copyOf(startVars),
                                    "default",
                                    "fiber_equipment_replacement"));
        }
        assertThat(afterField).isNotNull();
        assertThat(afterField.tasks().get(0).get("bpmn_task_id")).isEqualTo("vision_gate");

        Map<String, Object> afterEvidence = new LinkedHashMap<>(startVars);
        afterEvidence.put("evidenceAuditDecision", "PASS");
        BpmnAdvanceResponse closed =
                dispatcher.drainServiceTasks(
                        process, null, "default", afterField.tasks(), afterEvidence);
        assertThat(closed.tasks()).isEmpty();
        assertThat(closed.processCompleted()).isTrue();
        assertThat(closed.variables()).containsEntry("crm_callback", "completed");
    }

    @Test
    void equipmentReplacement_repairPath_whenRepairPossibleAndServiceRestored() throws Exception {
        String xml =
                new String(
                        new ClassPathResource("bpmn/fiber-equipment-replacement.bpmn")
                                .getInputStream()
                                .readAllBytes(),
                        StandardCharsets.UTF_8);
        EmbeddedBpmnEngineClient engine = new EmbeddedBpmnEngineClient(new BpmnXmlParser(), null);
        BpmnServiceTaskDispatcher dispatcher =
                new BpmnServiceTaskDispatcher(
                        List.of(
                                handler("wfm.autoassign", Map.of("auto_assign", true)),
                                handler("wfm.vision", Map.of("vision_ok", true)),
                                handler("wfm.evidenceaudit", Map.of("evidenceAuditDecision", "PASS")),
                                handler("wfm.inventory", Map.of("inventory_sync_skipped", true)),
                                handler("wfm.closure", Map.of("closure_ok", true)),
                                handler("wfm.crm", Map.of("crm_callback", "completed"))),
                        engine);

        ProcessInstanceDocument process = new ProcessInstanceDocument();
        process.setId("proc-repair");
        process.setProcessId("fiber_equipment_replacement");
        process.setOrderId("ord-repair");

        Map<String, Object> vars = new LinkedHashMap<>();
        vars.put("bpmn_xml", xml);
        vars.put("evaluate_gateway_conditions", true);
        vars.put("auditRequired", true);

        var started =
                engine.startProcess(
                        "fiber_equipment_replacement",
                        new BpmnStartRequest("proc-repair", vars, "default"));
        BpmnAdvanceResponse afterAssign =
                dispatcher.drainServiceTasks(process, null, "default", started.tasks(), vars);
        assertThat(afterAssign.tasks().get(0).get("bpmn_task_id")).isEqualTo("verify_equipment");

        engine.completeTask(
                "verify_equipment",
                new com.wfm.integrated.bpmn.dto.BpmnTaskCompleteRequest(
                        "proc-repair", Map.copyOf(vars), "default", "fiber_equipment_replacement"));

        Map<String, Object> afterDiagnosis = new LinkedHashMap<>(vars);
        afterDiagnosis.put("repairPossible", true);
        BpmnAdvanceResponse afterDiag =
                engine.completeTask(
                        "fault_diagnosis",
                        new com.wfm.integrated.bpmn.dto.BpmnTaskCompleteRequest(
                                "proc-repair",
                                afterDiagnosis,
                                "default",
                                "fiber_equipment_replacement"));
        assertThat(afterDiag.tasks().get(0).get("bpmn_task_id")).isEqualTo("repair_equipment");

        engine.completeTask(
                "repair_equipment",
                new com.wfm.integrated.bpmn.dto.BpmnTaskCompleteRequest(
                        "proc-repair",
                        Map.copyOf(afterDiagnosis),
                        "default",
                        "fiber_equipment_replacement"));

        Map<String, Object> afterTest = new LinkedHashMap<>(afterDiagnosis);
        afterTest.put("serviceRestored", true);
        BpmnAdvanceResponse afterRepairTest =
                engine.completeTask(
                        "test_after_repair",
                        new com.wfm.integrated.bpmn.dto.BpmnTaskCompleteRequest(
                                "proc-repair",
                                afterTest,
                                "default",
                                "fiber_equipment_replacement"));
        assertThat(afterRepairTest.tasks().get(0).get("bpmn_task_id")).isEqualTo("capture_evidence");

        BpmnAdvanceResponse afterEvidence =
                engine.completeTask(
                        "capture_evidence",
                        new com.wfm.integrated.bpmn.dto.BpmnTaskCompleteRequest(
                                "proc-repair",
                                afterTest,
                                "default",
                                "fiber_equipment_replacement"));
        assertThat(afterEvidence.tasks().get(0).get("bpmn_task_id")).isEqualTo("vision_gate");

        Map<String, Object> closeVars = new LinkedHashMap<>(afterTest);
        closeVars.put("evidenceAuditDecision", "PASS");
        BpmnAdvanceResponse closed =
                dispatcher.drainServiceTasks(
                        process, null, "default", afterEvidence.tasks(), closeVars);
        assertThat(closed.processCompleted()).isTrue();
    }

    @Test
    void equipmentReplacement_escalatePath_whenEscalateToL2() throws Exception {
        String xml =
                new String(
                        new ClassPathResource("bpmn/fiber-equipment-replacement.bpmn")
                                .getInputStream()
                                .readAllBytes(),
                        StandardCharsets.UTF_8);
        EmbeddedBpmnEngineClient engine = new EmbeddedBpmnEngineClient(new BpmnXmlParser(), null);
        BpmnServiceTaskDispatcher dispatcher =
                new BpmnServiceTaskDispatcher(
                        List.of(
                                handler("wfm.autoassign", Map.of("auto_assign", true)),
                                handler("wfm.vision", Map.of("vision_ok", true)),
                                handler("wfm.evidenceaudit", Map.of("evidenceAuditDecision", "PASS")),
                                handler("wfm.inventory", Map.of("inventory_sync_skipped", true)),
                                handler("wfm.closure", Map.of("closure_ok", true)),
                                handler("wfm.crm", Map.of("crm_callback", "completed"))),
                        engine);

        ProcessInstanceDocument process = new ProcessInstanceDocument();
        process.setId("proc-escalate");
        process.setProcessId("fiber_equipment_replacement");
        process.setOrderId("ord-escalate");

        Map<String, Object> vars = new LinkedHashMap<>();
        vars.put("bpmn_xml", xml);
        vars.put("evaluate_gateway_conditions", true);
        vars.put("auditRequired", true);

        var started =
                engine.startProcess(
                        "fiber_equipment_replacement",
                        new BpmnStartRequest("proc-escalate", vars, "default"));
        BpmnAdvanceResponse afterAssign =
                dispatcher.drainServiceTasks(process, null, "default", started.tasks(), vars);
        assertThat(afterAssign.tasks().get(0).get("bpmn_task_id")).isEqualTo("verify_equipment");

        engine.completeTask(
                "verify_equipment",
                new com.wfm.integrated.bpmn.dto.BpmnTaskCompleteRequest(
                        "proc-escalate", Map.copyOf(vars), "default", "fiber_equipment_replacement"));

        Map<String, Object> afterDiagnosis = new LinkedHashMap<>(vars);
        afterDiagnosis.put("escalateToL2", true);
        BpmnAdvanceResponse afterDiag =
                engine.completeTask(
                        "fault_diagnosis",
                        new com.wfm.integrated.bpmn.dto.BpmnTaskCompleteRequest(
                                "proc-escalate",
                                afterDiagnosis,
                                "default",
                                "fiber_equipment_replacement"));
        assertThat(afterDiag.tasks().get(0).get("bpmn_task_id")).isEqualTo("escalate_to_l2");

        BpmnAdvanceResponse afterEscalate =
                engine.completeTask(
                        "escalate_to_l2",
                        new com.wfm.integrated.bpmn.dto.BpmnTaskCompleteRequest(
                                "proc-escalate",
                                afterDiagnosis,
                                "default",
                                "fiber_equipment_replacement"));
        assertThat(afterEscalate.tasks().get(0).get("bpmn_task_id")).isEqualTo("capture_evidence");

        BpmnAdvanceResponse afterEvidence =
                engine.completeTask(
                        "capture_evidence",
                        new com.wfm.integrated.bpmn.dto.BpmnTaskCompleteRequest(
                                "proc-escalate",
                                afterDiagnosis,
                                "default",
                                "fiber_equipment_replacement"));
        assertThat(afterEvidence.tasks().get(0).get("bpmn_task_id")).isEqualTo("vision_gate");

        Map<String, Object> closeVars = new LinkedHashMap<>(afterDiagnosis);
        closeVars.put("evidenceAuditDecision", "PASS");
        BpmnAdvanceResponse closed =
                dispatcher.drainServiceTasks(
                        process, null, "default", afterEvidence.tasks(), closeVars);
        assertThat(closed.processCompleted()).isTrue();
    }

    private static BpmnServiceTaskHandler handler(String topic, Map<String, Object> output) {
        return new BpmnServiceTaskHandler() {
            @Override
            public String topic() {
                return topic;
            }

            @Override
            public Map<String, Object> execute(BpmnServiceTaskContext context) {
                return output;
            }
        };
    }
}
