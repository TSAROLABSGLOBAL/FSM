package com.wfm.integrated.bpmndefinition;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class BpmnXmlParserTest {

    private final BpmnXmlParser parser = new BpmnXmlParser();

    private static final String SIMPLE_BPMN = """
            <?xml version="1.0" encoding="UTF-8"?>
            <bpmn:definitions xmlns:bpmn="http://www.omg.org/spec/BPMN/20100524/MODEL"
              id="Def1" targetNamespace="http://example.com">
              <bpmn:process id="proc1" name="Test Process" isExecutable="true">
                <bpmn:startEvent id="start"/>
                <bpmn:userTask id="Task_A" name="Assess Site"/>
                <bpmn:userTask id="Task_B" name="Install Equipment"/>
                <bpmn:endEvent id="end"/>
                <bpmn:sequenceFlow id="f1" sourceRef="start" targetRef="Task_A"/>
                <bpmn:sequenceFlow id="f2" sourceRef="Task_A" targetRef="Task_B"/>
                <bpmn:sequenceFlow id="f3" sourceRef="Task_B" targetRef="end"/>
              </bpmn:process>
            </bpmn:definitions>
            """;

    private static final String MIXED_TASKS_BPMN = """
            <?xml version="1.0" encoding="UTF-8"?>
            <bpmn:definitions xmlns:bpmn="http://www.omg.org/spec/BPMN/20100524/MODEL"
              id="Def2" targetNamespace="http://example.com">
              <bpmn:process id="proc2" isExecutable="true">
                <bpmn:startEvent id="s"/>
                <bpmn:userTask    id="U1" name="User Step"/>
                <bpmn:serviceTask id="S1" name="Service Call"/>
                <bpmn:manualTask  id="M1" name="Manual Check"/>
                <bpmn:endEvent id="e"/>
                <bpmn:sequenceFlow sourceRef="s"  targetRef="U1"/>
                <bpmn:sequenceFlow sourceRef="U1" targetRef="S1"/>
                <bpmn:sequenceFlow sourceRef="S1" targetRef="M1"/>
                <bpmn:sequenceFlow sourceRef="M1" targetRef="e"/>
              </bpmn:process>
            </bpmn:definitions>
            """;

    @Test
    void parseTasks_extractsUserTasksInOrder() {
        List<Map<String, Object>> tasks = parser.parseTasks(SIMPLE_BPMN);

        assertThat(tasks).hasSize(2);
        assertThat(tasks.get(0).get("bpmn_task_id")).isEqualTo("Task_A");
        assertThat(tasks.get(0).get("name")).isEqualTo("Assess Site");
        assertThat(tasks.get(0).get("task_type")).isEqualTo("user_task");
        assertThat(tasks.get(1).get("bpmn_task_id")).isEqualTo("Task_B");
        assertThat(tasks.get(1).get("name")).isEqualTo("Install Equipment");
    }

    @Test
    void parseTasks_handlesMixedTaskTypes() {
        List<Map<String, Object>> tasks = parser.parseTasks(MIXED_TASKS_BPMN);

        assertThat(tasks).hasSize(3);
        assertThat(tasks.get(0).get("task_type")).isEqualTo("user_task");
        assertThat(tasks.get(1).get("task_type")).isEqualTo("service_task");
        assertThat(tasks.get(2).get("task_type")).isEqualTo("manual_task");
    }

    @Test
    void parseTasks_returnsEmptyForNullInput() {
        assertThat(parser.parseTasks(null)).isEmpty();
        assertThat(parser.parseTasks("")).isEmpty();
    }

    @Test
    void parseTasks_returnsEmptyForInvalidXml() {
        assertThat(parser.parseTasks("not xml at all")).isEmpty();
    }

    @Test
    void parseTasks_returnsEmptyWhenNoTaskElements() {
        String noTasks = """
                <?xml version="1.0"?>
                <bpmn:definitions xmlns:bpmn="http://www.omg.org/spec/BPMN/20100524/MODEL"
                  id="D" targetNamespace="http://t">
                  <bpmn:process id="p">
                    <bpmn:startEvent id="s"/>
                    <bpmn:endEvent id="e"/>
                  </bpmn:process>
                </bpmn:definitions>
                """;
        assertThat(parser.parseTasks(noTasks)).isEmpty();
    }

    @Test
    void parseTasks_setsDefaultTaskAttributes() {
        List<Map<String, Object>> tasks = parser.parseTasks(SIMPLE_BPMN);
        Map<String, Object> first = tasks.get(0);

        assertThat(first.get("priority")).isEqualTo("medium");
        assertThat(first.get("estimated_duration_minutes")).isEqualTo(60);
        assertThat(first.get("required_skills")).isEqualTo(List.of());
        assertThat(first.get("input_data")).isEqualTo(Map.of());
    }

    @Test
    void parseProcessProperties_readsCamundaAndWfmFlags() {
        String xml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <bpmn:definitions xmlns:bpmn="http://www.omg.org/spec/BPMN/20100524/MODEL"
                  xmlns:camunda="http://camunda.org/schema/1.0/bpmn"
                  xmlns:wfm="http://wfm.integrated/schema/bpmn"
                  id="Def3" targetNamespace="http://example.com">
                  <bpmn:process id="fiber_lite" name="Fiber lite" isExecutable="true">
                    <bpmn:extensionElements>
                      <camunda:properties>
                        <camunda:property name="wfm.taskMaterialization" value="on_activation"/>
                        <camunda:property name="wfm.evidenceAudit" value="false"/>
                      </camunda:properties>
                      <wfm:property name="autoAssign" value="true"/>
                    </bpmn:extensionElements>
                    <bpmn:startEvent id="start"/>
                    <bpmn:userTask id="Task_A" name="Install"/>
                    <bpmn:endEvent id="end"/>
                    <bpmn:sequenceFlow sourceRef="start" targetRef="Task_A"/>
                    <bpmn:sequenceFlow sourceRef="Task_A" targetRef="end"/>
                  </bpmn:process>
                </bpmn:definitions>
                """;

        Map<String, String> properties = parser.parseProcessProperties(xml);

        assertThat(properties)
                .containsEntry("wfm.taskMaterialization", "on_activation")
                .containsEntry("wfm.evidenceAudit", "false")
                .containsEntry("autoAssign", "true");
    }

    @Test
    void parseTasks_planningRequired_setsActivityTypeInInputData() {
        String xml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <bpmn:definitions xmlns:bpmn="http://www.omg.org/spec/BPMN/20100524/MODEL"
                  xmlns:camunda="http://camunda.org/schema/1.0/bpmn"
                  id="Def4" targetNamespace="http://example.com">
                  <bpmn:process id="p1" isExecutable="true">
                    <bpmn:startEvent id="start"/>
                    <bpmn:userTask id="install_design" name="Design and network plan">
                      <bpmn:extensionElements>
                        <camunda:properties>
                          <camunda:property name="wfm.planningRequired" value="true"/>
                          <camunda:property name="wfm.activityType" value="NETWORK_PLAN"/>
                        </camunda:properties>
                      </bpmn:extensionElements>
                    </bpmn:userTask>
                    <bpmn:endEvent id="end"/>
                    <bpmn:sequenceFlow sourceRef="start" targetRef="install_design"/>
                    <bpmn:sequenceFlow sourceRef="install_design" targetRef="end"/>
                  </bpmn:process>
                </bpmn:definitions>
                """;

        List<Map<String, Object>> tasks = parser.parseTasks(xml);

        assertThat(tasks).hasSize(1);
        @SuppressWarnings("unchecked")
        Map<String, Object> input = (Map<String, Object>) tasks.get(0).get("input_data");
        assertThat(input).containsEntry("activity_type", "NETWORK_PLAN");
    }
}
