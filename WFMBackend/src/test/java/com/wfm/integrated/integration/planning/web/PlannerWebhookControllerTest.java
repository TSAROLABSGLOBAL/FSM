package com.wfm.integrated.integration.planning.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wfm.integrated.common.web.GlobalExceptionHandler;
import com.wfm.integrated.integration.planning.PlanReadyEvent;
import com.wfm.integrated.integration.planning.PlanningCoordinationService;
import com.wfm.integrated.integration.planning.PlanningWorkflowAdvanceService;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.testsupport.WebMvcTestSupport;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = PlannerWebhookController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import({GlobalExceptionHandler.class, WebMvcTestSupport.class})
class PlannerWebhookControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private PlanningCoordinationService planningCoordinationService;

    @MockBean
    private PlanningWorkflowAdvanceService planningWorkflowAdvanceService;

    @Test
    void planReady_acceptsSnakeCasePayload() throws Exception {
        TaskInstanceDocument task = new TaskInstanceDocument();
        task.setId("t1");
        task.setOrderId("wo-1");
        task.setStatus("pending");
        task.setOperationalPhase("asset_reservation_pending");
        task.setUpdatedAt(Instant.now());
        when(planningCoordinationService.onPlanReady(any())).thenReturn(task);

        mockMvc.perform(
                        post("/integration/planner/plan-ready")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                        {
                                          "work_order_id": "wo-1",
                                          "task_id": "t1",
                                          "plan_ref": "PLAN-1",
                                          "bom_ref": "BOM-1",
                                          "plan_version": "v1",
                                          "approval_status": "approved"
                                        }
                                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.taskId").value("t1"))
                .andExpect(jsonPath("$.operationalPhase").value("asset_reservation_pending"));

        ArgumentCaptor<PlanReadyEvent> captor = ArgumentCaptor.forClass(PlanReadyEvent.class);
        verify(planningCoordinationService).onPlanReady(captor.capture());
        assertThat(captor.getValue().planRef()).isEqualTo("PLAN-1");
        assertThat(captor.getValue().bomRef()).isEqualTo("BOM-1");
        assertThat(captor.getValue().approvalStatus()).isEqualTo("approved");
    }

    @Test
    void toEvent_readsCamelCase() {
        PlanReadyEvent event =
                PlannerWebhookController.toEvent(
                        Map.of(
                                "workOrderId", "wo",
                                "taskId", "t",
                                "planRef", "p",
                                "approvalStatus", "approved"));
        assertThat(event.workOrderId()).isEqualTo("wo");
        assertThat(event.taskId()).isEqualTo("t");
        assertThat(event.planRef()).isEqualTo("p");
    }
}
