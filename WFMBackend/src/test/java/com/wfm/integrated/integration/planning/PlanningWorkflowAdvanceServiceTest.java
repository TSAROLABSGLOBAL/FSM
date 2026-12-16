package com.wfm.integrated.integration.planning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.wfm.integrated.config.PlanningIntegrationProperties;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.phase.OperationalPhase;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import com.wfm.integrated.process.service.ProcessService;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.TaskInstanceResponse;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PlanningWorkflowAdvanceServiceTest {

    @Mock private TaskInstanceRepository taskRepository;
    @Mock private PlanningCoordinationService planningCoordinationService;
    @Mock private ProcessService processService;

    private PlanningWorkflowAdvanceService service;

    @BeforeEach
    void setUp() {
        PlanningIntegrationProperties props =
                new PlanningIntegrationProperties(
                        "http",
                        List.of("NETWORK_PLAN"),
                        List.of(),
                        Map.of(),
                        new PlanningIntegrationProperties.Http(null, "/integration/planner/plan-ready", null),
                        true,
                        new PlanningIntegrationProperties.SharepointIngest(true, 30_000L));
        service =
                new PlanningWorkflowAdvanceService(
                        props, planningCoordinationService, taskRepository, processService);
    }

    @Test
    void advanceAfterApprovedDocument_completesPlanningTask() {
        TaskInstanceDocument task = planningTask("t1");
        when(taskRepository.findById("t1")).thenReturn(Optional.of(task));
        when(planningCoordinationService.onPlanReady(any())).thenAnswer(inv -> {
            TaskInstanceDocument t = planningTask("t1");
            t.setOperationalPhase(OperationalPhase.ASSET_RESERVATION_PENDING.wireValue());
            return t;
        });
        TaskInstanceResponse completed = org.mockito.Mockito.mock(TaskInstanceResponse.class);
        when(completed.status()).thenReturn("completed");
        when(processService.completePlanningDesignTask("t1", "default")).thenReturn(completed);

        TaskInstanceResponse result =
                service.advanceAfterApprovedDocument(
                        "t1",
                        "default",
                        "wo-1_t1_planning_v1_approved.pdf",
                        "/sharepoint/wo-1_t1_planning_v1_approved.pdf");

        assertThat(result).isNotNull();
        assertThat(result.status()).isEqualTo("completed");
        verify(processService).completePlanningDesignTask("t1", "default");
    }

    @Test
    void advanceAfterApprovedDocument_skipsNonApprovedFilename() {
        TaskInstanceDocument task = planningTask("t1");
        when(taskRepository.findById("t1")).thenReturn(Optional.of(task));

        TaskInstanceResponse result =
                service.advanceAfterApprovedDocument(
                        "t1", "default", "wo-1_t1_planning_v1_draft.pdf", null);

        assertThat(result).isNull();
        verify(processService, never()).completePlanningDesignTask(any(), any());
    }

    private static TaskInstanceDocument planningTask(String id) {
        TaskInstanceDocument doc = new TaskInstanceDocument();
        doc.setId(id);
        doc.setTenantId("default");
        doc.setOrderId("wo-1");
        doc.setStatus("pending");
        doc.setOperationalPhase(OperationalPhase.PLANNING_PENDING.wireValue());
        doc.setInputData(Map.of("activity_type", "NETWORK_PLAN"));
        doc.setCreatedAt(Instant.now());
        doc.setUpdatedAt(Instant.now());
        return doc;
    }
}
