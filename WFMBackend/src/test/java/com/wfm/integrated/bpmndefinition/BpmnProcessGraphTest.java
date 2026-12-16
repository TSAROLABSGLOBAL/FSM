package com.wfm.integrated.bpmndefinition;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class BpmnProcessGraphTest {

    private final BpmnXmlParser parser = new BpmnXmlParser();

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
    void withoutConditionEval_exclusiveTakesDefault() {
        BpmnProcessGraph graph = parser.parseGraph(WITH_GATEWAY);
        List<Map<String, Object>> next = graph.nextTasksAfter("field", Map.of(), false, false);
        assertThat(next).hasSize(1);
        assertThat(next.get(0).get("bpmn_task_id")).isEqualTo("close");
    }

    @Test
    void withConditionEval_exclusiveTakesMatchingBranch() {
        BpmnProcessGraph graph = parser.parseGraph(WITH_GATEWAY);
        List<Map<String, Object>> next =
                graph.nextTasksAfter("field", Map.of("auditRequired", true), true, false);
        assertThat(next).hasSize(1);
        assertThat(next.get(0).get("bpmn_task_id")).isEqualTo("audit");
    }

    @Test
    void withConditionEval_skipWhenAuditDisabled() {
        BpmnProcessGraph graph = parser.parseGraph(WITH_GATEWAY);
        List<Map<String, Object>> next =
                graph.nextTasksAfter("field", Map.of("auditRequired", false), true, false);
        assertThat(next).hasSize(1);
        assertThat(next.get(0).get("bpmn_task_id")).isEqualTo("close");
    }

    @Test
    void withConditionEval_passDecisionGateway() {
        String xml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <bpmn:definitions xmlns:bpmn="http://www.omg.org/spec/BPMN/20100524/MODEL"
                  id="DefD" targetNamespace="http://example.com">
                  <bpmn:process id="p" isExecutable="true">
                    <bpmn:startEvent id="start"/>
                    <bpmn:serviceTask id="ai_audit" name="AI evidence audit"/>
                    <bpmn:exclusiveGateway id="gw" default="f_fail"/>
                    <bpmn:userTask id="manual" name="Manual audit"/>
                    <bpmn:serviceTask id="assets" name="Inventory sync"/>
                    <bpmn:endEvent id="end"/>
                    <bpmn:sequenceFlow id="f1" sourceRef="start" targetRef="ai_audit"/>
                    <bpmn:sequenceFlow id="f2" sourceRef="ai_audit" targetRef="gw"/>
                    <bpmn:sequenceFlow id="f_pass" sourceRef="gw" targetRef="assets">
                      <bpmn:conditionExpression>${evidenceAuditDecision == 'PASS'}</bpmn:conditionExpression>
                    </bpmn:sequenceFlow>
                    <bpmn:sequenceFlow id="f_fail" sourceRef="gw" targetRef="manual"/>
                    <bpmn:sequenceFlow id="f3" sourceRef="manual" targetRef="assets"/>
                    <bpmn:sequenceFlow id="f4" sourceRef="assets" targetRef="end"/>
                  </bpmn:process>
                </bpmn:definitions>
                """;
        BpmnProcessGraph graph = parser.parseGraph(xml);
        List<Map<String, Object>> pass =
                graph.nextTasksAfter(
                        "ai_audit", Map.of("evidenceAuditDecision", "PASS"), true, true);
        assertThat(pass.get(0).get("bpmn_task_id")).isEqualTo("assets");

        List<Map<String, Object>> fail =
                graph.nextTasksAfter(
                        "ai_audit", Map.of("evidenceAuditDecision", "FAIL"), true, true);
        assertThat(fail.get(0).get("bpmn_task_id")).isEqualTo("manual");
    }
}
