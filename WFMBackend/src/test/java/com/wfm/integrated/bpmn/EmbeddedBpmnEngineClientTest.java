package com.wfm.integrated.bpmn;

import static org.assertj.core.api.Assertions.assertThat;

import com.wfm.integrated.bpmn.dto.BpmnAdvanceResponse;
import com.wfm.integrated.bpmn.dto.BpmnStartRequest;
import com.wfm.integrated.bpmndefinition.BpmnXmlParser;
import java.util.Map;
import org.junit.jupiter.api.Test;

class EmbeddedBpmnEngineClientTest {

    private static final String LINEAR = """
            <?xml version="1.0" encoding="UTF-8"?>
            <bpmn:definitions xmlns:bpmn="http://www.omg.org/spec/BPMN/20100524/MODEL"
              id="Def1" targetNamespace="http://example.com">
              <bpmn:process id="proc1" isExecutable="true">
                <bpmn:startEvent id="start"/>
                <bpmn:userTask id="Task_A" name="Install"/>
                <bpmn:userTask id="Task_B" name="Sign-off"/>
                <bpmn:endEvent id="end"/>
                <bpmn:sequenceFlow sourceRef="start" targetRef="Task_A"/>
                <bpmn:sequenceFlow sourceRef="Task_A" targetRef="Task_B"/>
                <bpmn:sequenceFlow sourceRef="Task_B" targetRef="end"/>
              </bpmn:process>
            </bpmn:definitions>
            """;

    private final EmbeddedBpmnEngineClient client = new EmbeddedBpmnEngineClient(new BpmnXmlParser(), null);

    @Test
    void startProcess_withXml_returnsFirstUserTask() {
        var response =
                client.startProcess(
                        "fiber_lite",
                        new BpmnStartRequest("inst-1", Map.of("bpmn_xml", LINEAR), "default"));

        assertThat(client.isEmbedded()).isTrue();
        assertThat(response.executionId()).isEqualTo("embedded-inst-1");
        assertThat(response.tasks()).hasSize(1);
        assertThat(response.tasks().get(0).get("bpmn_task_id")).isEqualTo("Task_A");
    }

    @Test
    void completeTask_advancesToNextUserTask() {
        client.startProcess(
                "fiber_lite", new BpmnStartRequest("inst-2", Map.of("bpmn_xml", LINEAR), "default"));

        BpmnAdvanceResponse advance =
                client.completeTask(
                        "Task_A",
                        new com.wfm.integrated.bpmn.dto.BpmnTaskCompleteRequest(
                                "inst-2", Map.of("ok", true), "default", "fiber_lite"));

        assertThat(advance.tasks()).hasSize(1);
        assertThat(advance.tasks().get(0).get("bpmn_task_id")).isEqualTo("Task_B");
        assertThat(advance.processCompleted()).isFalse();
    }

    @Test
    void completeTask_lastTask_marksProcessCompleted() {
        client.startProcess(
                "fiber_lite", new BpmnStartRequest("inst-3", Map.of("bpmn_xml", LINEAR), "default"));
        client.completeTask(
                "Task_A",
                new com.wfm.integrated.bpmn.dto.BpmnTaskCompleteRequest(
                        "inst-3", Map.of(), "default", "fiber_lite"));

        BpmnAdvanceResponse advance =
                client.completeTask(
                        "Task_B",
                        new com.wfm.integrated.bpmn.dto.BpmnTaskCompleteRequest(
                                "inst-3", Map.of(), "default", "fiber_lite"));

        assertThat(advance.tasks()).isEmpty();
        assertThat(advance.processCompleted()).isTrue();
    }

    private static final String WITH_GATEWAY = """
            <?xml version="1.0" encoding="UTF-8"?>
            <bpmn:definitions xmlns:bpmn="http://www.omg.org/spec/BPMN/20100524/MODEL"
              id="DefG" targetNamespace="http://example.com">
              <bpmn:process id="p" isExecutable="true">
                <bpmn:startEvent id="start"/>
                <bpmn:userTask id="field" name="Field"/>
                <bpmn:exclusiveGateway id="gw" default="f_skip"/>
                <bpmn:userTask id="audit" name="Manual audit"/>
                <bpmn:userTask id="close" name="Close"/>
                <bpmn:endEvent id="end"/>
                <bpmn:sequenceFlow id="f1" sourceRef="start" targetRef="field"/>
                <bpmn:sequenceFlow id="f2" sourceRef="field" targetRef="gw"/>
                <bpmn:sequenceFlow id="f_audit" sourceRef="gw" targetRef="audit">
                  <bpmn:conditionExpression>${auditRequired == true}</bpmn:conditionExpression>
                </bpmn:sequenceFlow>
                <bpmn:sequenceFlow id="f_skip" sourceRef="gw" targetRef="close"/>
                <bpmn:sequenceFlow id="f3" sourceRef="audit" targetRef="close"/>
                <bpmn:sequenceFlow id="f4" sourceRef="close" targetRef="end"/>
              </bpmn:process>
            </bpmn:definitions>
            """;

    @Test
    void completeTask_withGatewayEval_takesMatchingBranch() {
        client.startProcess(
                "gw",
                new BpmnStartRequest(
                        "inst-gw",
                        Map.of(
                                "bpmn_xml",
                                WITH_GATEWAY,
                                EmbeddedBpmnEngineClient.EVALUATE_CONDITIONS_KEY,
                                true),
                        "default"));

        BpmnAdvanceResponse advance =
                client.completeTask(
                        "field",
                        new com.wfm.integrated.bpmn.dto.BpmnTaskCompleteRequest(
                                "inst-gw",
                                Map.of(
                                        "auditRequired",
                                        true,
                                        EmbeddedBpmnEngineClient.EVALUATE_CONDITIONS_KEY,
                                        true),
                                "default",
                                "gw"));

        assertThat(advance.tasks()).hasSize(1);
        assertThat(advance.tasks().get(0).get("bpmn_task_id")).isEqualTo("audit");
    }

    @Test
    void completeTask_withGatewayEval_takesDefaultWhenNoMatch() {
        client.startProcess(
                "gw2",
                new BpmnStartRequest(
                        "inst-gw2",
                        Map.of(
                                "bpmn_xml",
                                WITH_GATEWAY,
                                EmbeddedBpmnEngineClient.EVALUATE_CONDITIONS_KEY,
                                true),
                        "default"));

        BpmnAdvanceResponse advance =
                client.completeTask(
                        "field",
                        new com.wfm.integrated.bpmn.dto.BpmnTaskCompleteRequest(
                                "inst-gw2",
                                Map.of(
                                        "auditRequired",
                                        false,
                                        EmbeddedBpmnEngineClient.EVALUATE_CONDITIONS_KEY,
                                        true),
                                "default",
                                "gw2"));

        assertThat(advance.tasks()).hasSize(1);
        assertThat(advance.tasks().get(0).get("bpmn_task_id")).isEqualTo("close");
    }
}
