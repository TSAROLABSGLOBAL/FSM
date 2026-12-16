package com.wfm.integrated.integration.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.wfm.integrated.order.domain.OrderDocument;
import com.wfm.integrated.order.service.OrderService;
import com.wfm.integrated.order.service.ProcessKeyResolver;
import com.wfm.integrated.process.service.ProcessService;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.ProcessExecutionRequest;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.ProcessExecutionResponse;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.ProcessInstanceCreate;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.ProcessInstanceResponse;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.TaskInstanceCreate;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.TaskInstanceResponse;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class OrderIngestionOrchestratorTest {

    @Mock
    private OrderProcessorService orderProcessorService;

    @Mock
    private OrderService orderService;

    @Mock
    private ProcessService processService;

    @Mock
    private ProcessKeyResolver processKeyResolver;

    private OrderIngestionOrchestrator orchestrator;

    @BeforeEach
    void setUp() {
        orchestrator =
                new OrderIngestionOrchestrator(
                        orderProcessorService, orderService, processService, processKeyResolver);
    }

    @Test
    void processIncomingOrder_startsBpmnViaExecuteProcess() {
        Map<String, Object> processed = ingestProcessedPayload();
        OrderDocument order = savedOrder("order-1");

        when(orderProcessorService.processOrder(any(), eq("XML"), eq("default"))).thenReturn(processed);
        when(orderService.saveDocument(any())).thenReturn(order);
        when(processKeyResolver.resolveFromPayload(any()))
                .thenReturn(Optional.of("fiber_feasibility_check"));
        when(processService.executeProcess(any(ProcessExecutionRequest.class), eq("default")))
                .thenReturn(
                        new ProcessExecutionResponse(
                                "proc-1", "exec-1", "in_progress", List.of("task-1"), "ok"));

        Map<String, Object> result =
                orchestrator.processIncomingOrder("<xml/>", "XML", "OSM", "default", true);

        ArgumentCaptor<ProcessExecutionRequest> captor =
                ArgumentCaptor.forClass(ProcessExecutionRequest.class);
        verify(processService).executeProcess(captor.capture(), eq("default"));
        assertThat(captor.getValue().processId()).isEqualTo("fiber_feasibility_check");
        assertThat(captor.getValue().autoAssignTasks()).isTrue();
        assertThat(captor.getValue().inputData()).containsKey("location");
        verify(processService, never()).createProcessInstance(any(), any());
        verify(processService, never()).createTaskInstance(any(), any());
        assertThat(result.get("tasks_created")).isEqualTo(1);
        assertThat(result.get("order_id")).isEqualTo("order-1");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> processResults =
                (List<Map<String, Object>>) result.get("process_results");
        assertThat(processResults.get(0).get("execution_mode")).isEqualTo("BPMN");
    }

    @Test
    void processIncomingOrder_autoAssignDisabled_passesFlagToExecuteProcess() {
        Map<String, Object> processed = ingestProcessedPayload();
        OrderDocument order = savedOrder("order-2");

        when(orderProcessorService.processOrder(any(), eq("XML"), eq("default"))).thenReturn(processed);
        when(orderService.saveDocument(any())).thenReturn(order);
        when(processKeyResolver.resolveFromPayload(any()))
                .thenReturn(Optional.of("fiber_feasibility_check"));
        when(processService.executeProcess(any(ProcessExecutionRequest.class), eq("default")))
                .thenReturn(
                        new ProcessExecutionResponse(
                                "proc-2", "exec-2", "in_progress", List.of("task-2"), "ok"));

        orchestrator.processIncomingOrder("<xml/>", "XML", "OSM", "default", false);

        ArgumentCaptor<ProcessExecutionRequest> captor =
                ArgumentCaptor.forClass(ProcessExecutionRequest.class);
        verify(processService).executeProcess(captor.capture(), eq("default"));
        assertThat(captor.getValue().autoAssignTasks()).isFalse();
        verify(processService, never()).smartAutoAssign(any(), any());
    }

    @Test
    void processIncomingOrder_fallsBackToLegacyWhenNoProcessKey() {
        Map<String, Object> processed = ingestProcessedPayload();
        OrderDocument order = savedOrder("order-3");

        when(orderProcessorService.processOrder(any(), eq("XML"), eq("default"))).thenReturn(processed);
        when(orderService.saveDocument(any())).thenReturn(order);
        when(processKeyResolver.resolveFromPayload(any())).thenReturn(Optional.empty());
        when(processKeyResolver.normalizeIdentifiedProcessId("FiberFeasibility")).thenReturn(null);
        when(processService.createProcessInstance(any(ProcessInstanceCreate.class), eq("default")))
                .thenReturn(
                        new ProcessInstanceResponse(
                                "proc-3",
                                "default",
                                "FiberFeasibility",
                                "order-3",
                                Map.of(),
                                "high",
                                "in_progress",
                                "started",
                                null,
                                null,
                                null,
                                null,
                                null,
                                List.of(),
                                null,
                                null,
                                null,
                                null));
        when(processService.createTaskInstance(any(TaskInstanceCreate.class), eq("default")))
                .thenReturn(
                        new TaskInstanceResponse(
                                "task-3",
                                "default",
                                "td-1",
                                "proc-3",
                                "bpmn-1",
                                "Fiber-Install",
                                "user_task",
                                Map.of(),
                                List.of("Install_knowledge"),
                                60,
                                "high",
                                "pending",
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                Map.of("lat", 41.9, "lon", -87.65),
                                null,
                                null,
                                null,
                                "order-3",
                                null,
                                List.of(),
                                null,
                                null,
                                null,
                                null,
                                null,
                                List.of()));

        orchestrator.processIncomingOrder("<xml/>", "XML", "OSM", "default", true);

        ArgumentCaptor<TaskInstanceCreate> captor = ArgumentCaptor.forClass(TaskInstanceCreate.class);
        verify(processService).createTaskInstance(captor.capture(), eq("default"));
        assertThat(captor.getValue().requiredSkills()).contains("Install_knowledge");
        assertThat(captor.getValue().location()).containsEntry("lat", 41.9);
        verify(processService).smartAutoAssign("task-3", "default");
        verify(processService, never()).executeProcess(any(), any());
    }

    private static Map<String, Object> ingestProcessedPayload() {
        Map<String, Object> location = Map.of("lat", 41.9, "lon", -87.65);
        Map<String, Object> task = new HashMap<>();
        task.put("id", "task-def-1");
        task.put("task_name", "Fiber-Install");
        task.put("task_type", "user_task");
        task.put("required_skills", List.of("Install_knowledge"));
        task.put("estimated_duration_minutes", 60);
        task.put("source_item", Map.of());

        Map<String, Object> process =
                Map.of(
                        "process_name",
                        "FiberFeasibility",
                        "process_id",
                        "FiberFeasibility",
                        "execution_mode",
                        "DYNAMIC");

        Map<String, Object> processed = new HashMap<>();
        processed.put("parsed_payload", Map.of("category", "FiberFeasibility"));
        processed.put("identified_processes", List.of(process));
        processed.put("identified_tasks", List.of(task));
        processed.put("priority", "high");
        processed.put("location", location);
        processed.put("external_id", "EXT-INGEST-1");
        return processed;
    }

    private static OrderDocument savedOrder(String id) {
        OrderDocument doc = new OrderDocument();
        doc.setId(id);
        doc.setExternalId("EXT-INGEST-1");
        doc.setTenantId("default");
        doc.setStatus("pending");
        return doc;
    }
}
