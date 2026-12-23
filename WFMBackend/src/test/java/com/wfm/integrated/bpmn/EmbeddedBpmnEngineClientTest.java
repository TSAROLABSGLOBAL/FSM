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

    private static final String WITH_CATCH = """
            <?xml version="1.0" encoding="UTF-8"?>
            <bpmn:definitions xmlns:bpmn="http://www.omg.org/spec/BPMN/20100524/MODEL"
              id="DefC" targetNamespace="http://example.com">
              <bpmn:message id="Message_externalTestResultReceived" name="externalTestResultReceived"/>
              <bpmn:process id="p" isExecutable="true">
                <bpmn:startEvent id="start"/>
                <bpmn:userTask id="photos" name="Photos"/>
                <bpmn:intermediateCatchEvent id="externalTestResultReceived" name="externalTestResultReceived">
                  <bpmn:messageEventDefinition messageRef="Message_externalTestResultReceived"/>
                </bpmn:intermediateCatchEvent>
                <bpmn:exclusiveGateway id="gw" default="f_error"/>
                <bpmn:userTask id="fiber_acceptance_test" name="Acceptance"/>
                <bpmn:userTask id="fiber_acceptance_retest" name="Retest"/>
                <bpmn:userTask id="manual_audit" name="Manual audit"/>
                <bpmn:endEvent id="end"/>
                <bpmn:sequenceFlow sourceRef="start" targetRef="photos"/>
                <bpmn:sequenceFlow sourceRef="photos" targetRef="externalTestResultReceived"/>
                <bpmn:sequenceFlow sourceRef="externalTestResultReceived" targetRef="gw"/>
                <bpmn:sequenceFlow id="f_pass" sourceRef="gw" targetRef="fiber_acceptance_test">
                  <bpmn:conditionExpression>${externalResultStatus == 'passed'}</bpmn:conditionExpression>
                </bpmn:sequenceFlow>
                <bpmn:sequenceFlow id="f_fail" sourceRef="gw" targetRef="fiber_acceptance_retest">
                  <bpmn:conditionExpression>${externalResultStatus == 'failed'}</bpmn:conditionExpression>
                </bpmn:sequenceFlow>
                <bpmn:sequenceFlow id="f_error" sourceRef="gw" targetRef="manual_audit"/>
                <bpmn:sequenceFlow sourceRef="fiber_acceptance_test" targetRef="end"/>
                <bpmn:sequenceFlow sourceRef="fiber_acceptance_retest" targetRef="end"/>
                <bpmn:sequenceFlow sourceRef="manual_audit" targetRef="end"/>
              </bpmn:process>
            </bpmn:definitions>
            """;

    @Test
    void completeTask_stopsAtMessageCatch() {
        client.startProcess("catch", new BpmnStartRequest("inst-catch", Map.of("bpmn_xml", WITH_CATCH), "default"));
        BpmnAdvanceResponse advance =
                client.completeTask(
                        "photos",
                        new com.wfm.integrated.bpmn.dto.BpmnTaskCompleteRequest(
                                "inst-catch", Map.of(), "default", "catch"));
        assertThat(advance.tasks()).hasSize(1);
        assertThat(advance.tasks().get(0).get("bpmn_task_id")).isEqualTo("externalTestResultReceived");
        assertThat(advance.processCompleted()).isFalse();
    }

    @Test
    void correlateMessage_routesPassedFailedAndError() {
        correlateAndAssert("inst-pass", "passed", "fiber_acceptance_test");
        correlateAndAssert("inst-fail", "failed", "fiber_acceptance_retest");
        correlateAndAssert("inst-error", "error", "manual_audit");
    }

    private void correlateAndAssert(String instanceId, String status, String expectedTask) {
        client.startProcess("catch", new BpmnStartRequest(instanceId, Map.of("bpmn_xml", WITH_CATCH), "default"));
        client.completeTask(
                "photos",
                new com.wfm.integrated.bpmn.dto.BpmnTaskCompleteRequest(
                        instanceId, Map.of(), "default", "catch"));
        BpmnAdvanceResponse advance =
                client.correlateMessage(
                        "externalTestResultReceived",
                        new com.wfm.integrated.bpmn.dto.BpmnMessageCorrelateRequest(
                                instanceId,
                                "embedded-" + instanceId,
                                Map.of(
                                        "externalResultStatus",
                                        status,
                                        "externalResultId",
                                        "OTDR-1",
                                        "externalResultSlot",
                                        "otdr",
                                        EmbeddedBpmnEngineClient.EVALUATE_CONDITIONS_KEY,
                                        true),
                                "default",
                                "catch"));
        assertThat(advance.tasks()).hasSize(1);
        assertThat(advance.tasks().get(0).get("bpmn_task_id")).isEqualTo(expectedTask);
    }
}
