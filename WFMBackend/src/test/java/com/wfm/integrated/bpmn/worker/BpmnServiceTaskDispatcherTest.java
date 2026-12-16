package com.wfm.integrated.bpmn.worker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.wfm.integrated.bpmn.BpmnEngineClient;
import com.wfm.integrated.bpmn.dto.BpmnAdvanceResponse;
import com.wfm.integrated.process.domain.ProcessInstanceDocument;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class BpmnServiceTaskDispatcherTest {

    @Mock
    private BpmnEngineClient bpmnEngineClient;

    @Test
    void drainServiceTasks_runsHandlerAndReturnsNextUserTask() {
        BpmnServiceTaskHandler handler =
                new BpmnServiceTaskHandler() {
                    @Override
                    public String topic() {
                        return "wfm.autoassign";
                    }

                    @Override
                    public Map<String, Object> execute(BpmnServiceTaskContext context) {
                        return Map.of("auto_assign_count", 1);
                    }
                };
        BpmnServiceTaskDispatcher dispatcher =
                new BpmnServiceTaskDispatcher(List.of(handler), bpmnEngineClient);

        ProcessInstanceDocument process = new ProcessInstanceDocument();
        process.setId("proc-1");
        process.setProcessId("fiber");
        process.setExecutionId("exec-1");

        when(bpmnEngineClient.completeTask(eq("Assign"), any()))
                .thenReturn(
                        new BpmnAdvanceResponse(
                                "exec-1",
                                List.of(
                                        Map.of(
                                                "bpmn_task_id",
                                                "Install",
                                                "name",
                                                "Install",
                                                "task_type",
                                                "user_task")),
                                Map.of(),
                                false));

        BpmnAdvanceResponse result =
                dispatcher.drainServiceTasks(
                        process,
                        null,
                        "default",
                        List.of(
                                Map.of(
                                        "bpmn_task_id",
                                        "Assign",
                                        "name",
                                        "Auto Assign",
                                        "task_type",
                                        "service_task",
                                        "implementation",
                                        "wfm.autoAssign")),
                        Map.of());

        assertThat(result.tasks()).hasSize(1);
        assertThat(result.tasks().get(0).get("bpmn_task_id")).isEqualTo("Install");
        verify(bpmnEngineClient).completeTask(eq("Assign"), any());
    }

    @Test
    void drainServiceTasks_keepsLaterUserTaskWhenEngineDoesNotAdvance() {
        BpmnServiceTaskDispatcher dispatcher = new BpmnServiceTaskDispatcher(List.of(), bpmnEngineClient);
        ProcessInstanceDocument process = new ProcessInstanceDocument();
        process.setId("proc-1");
        process.setProcessId("fiber_equipment_replacement");
        when(bpmnEngineClient.completeTask(eq("auto_assign"), any())).thenReturn(BpmnAdvanceResponse.empty());

        BpmnAdvanceResponse result =
                dispatcher.drainServiceTasks(
                        process,
                        null,
                        "default",
                        List.of(
                                Map.of(
                                        "bpmn_task_id",
                                        "auto_assign",
                                        "name",
                                        "Auto Assign",
                                        "task_type",
                                        "service_task",
                                        "implementation",
                                        "wfm.autoAssign"),
                                Map.of(
                                        "bpmn_task_id",
                                        "repair_equipment",
                                        "name",
                                        "Repair Equipment",
                                        "task_type",
                                        "user_task")),
                        Map.of());

        assertThat(result.tasks()).extracting(task -> task.get("bpmn_task_id")).containsExactly("repair_equipment");
    }
}
