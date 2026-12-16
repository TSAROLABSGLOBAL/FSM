package com.wfm.integrated.scheduling.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wfm.integrated.common.web.GlobalExceptionHandler;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import com.wfm.integrated.scheduling.service.BatchDispatchService;
import com.wfm.integrated.scheduling.service.BatchDispatchService.AssignmentPlan;
import com.wfm.integrated.scheduling.service.BatchDispatchService.BatchDispatchResult;
import com.wfm.integrated.scheduling.service.ConstraintBasedDispatcher;
import com.wfm.integrated.scheduling.service.DispatchCandidate;
import com.wfm.integrated.scheduling.service.SlaDeadlineService;
import com.wfm.integrated.testsupport.WebMvcTestSupport;
import com.wfm.integrated.vendor.domain.TechnicianDocument;
import com.wfm.integrated.vendor.repository.TechnicianRepository;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = DispatchController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import({GlobalExceptionHandler.class, WebMvcTestSupport.class})
class DispatchControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private BatchDispatchService batchDispatchService;

    @MockBean
    private ConstraintBasedDispatcher dispatcher;

    @MockBean
    private TaskInstanceRepository taskRepository;

    @MockBean
    private TechnicianRepository technicianRepository;

    @MockBean
    private SlaDeadlineService slaDeadlineService;

    @Test
    void optimizeDispatch_emptyBody_returns400() throws Exception {
        mockMvc.perform(
                        post("/api/v1/dispatch/optimize").contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());
    }

    @Test
    void optimizeDispatch_dryRun_returns200WithPlan() throws Exception {
        BatchDispatchResult result = new BatchDispatchResult(
                "plan-123",
                List.of(new AssignmentPlan("task-1", "Task 1", "tech-1", "Alice", 90.0, 10, "good", true)),
                List.of(),
                "v1.0",
                3);
        when(batchDispatchService.optimize(isNull(), eq(true), anyString())).thenReturn(result);

        mockMvc.perform(post("/api/v1/dispatch/optimize")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dryRun\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.planId").value("plan-123"))
                .andExpect(jsonPath("$.assignments[0].taskId").value("task-1"))
                .andExpect(jsonPath("$.assignments[0].dryRun").value(true))
                .andExpect(jsonPath("$.optimizerVersion").value("v1.0"));
    }

    @Test
    void optimizeDispatch_executeMode_returns200AndCallsService() throws Exception {
        BatchDispatchResult result = new BatchDispatchResult(
                "plan-456", List.of(), List.of("task-x"), "v1.0", 2);
        when(batchDispatchService.optimize(isNull(), eq(false), anyString())).thenReturn(result);

        mockMvc.perform(post("/api/v1/dispatch/optimize")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dryRun\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unassignableTaskIds[0]").value("task-x"));

        verify(batchDispatchService).optimize(isNull(), eq(false), anyString());
    }

    @Test
    void optimizeDispatch_specificTaskIds_passedToService() throws Exception {
        BatchDispatchResult result = new BatchDispatchResult("plan-789", List.of(), List.of(), "v1.0", 1);
        when(batchDispatchService.optimize(any(), anyBoolean(), anyString())).thenReturn(result);

        mockMvc.perform(post("/api/v1/dispatch/optimize")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"taskIds\":[\"task-a\",\"task-b\"],\"dryRun\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.planId").value("plan-789"));
    }

    @Test
    void pendingTasks_returns200WithList() throws Exception {
        TaskInstanceDocument task = new TaskInstanceDocument();
        task.setId("task-pending-1");
        task.setName("Install Router");
        task.setPriority("high");
        task.setEstimatedDurationMinutes(60);
        when(taskRepository.findUnassigned(anyString())).thenReturn(List.of(task));
        when(dispatcher.rankCandidates(any())).thenReturn(List.of());

        mockMvc.perform(get("/api/v1/dispatch/tasks/pending"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].taskId").value("task-pending-1"))
                .andExpect(jsonPath("$[0].priority").value("high"));
    }

    @Test
    void pendingTasks_withTopCandidate_includesTopCandidateInResponse() throws Exception {
        TaskInstanceDocument task = new TaskInstanceDocument();
        task.setId("t1");
        task.setName("Repair");
        task.setPriority("medium");
        task.setEstimatedDurationMinutes(45);
        when(taskRepository.findUnassigned(anyString())).thenReturn(List.of(task));

        DispatchCandidate candidate = new DispatchCandidate(
                "tech-5", "Bob", 88.0, 0.88, 12, 0, 100.0, 75.0, "skill+travel match", true, null);
        when(dispatcher.rankCandidates(any())).thenReturn(List.of(candidate));

        mockMvc.perform(get("/api/v1/dispatch/tasks/pending"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].topCandidate.technicianId").value("tech-5"))
                .andExpect(jsonPath("$[0].topCandidate.score").value(88.0));
    }

    @Test
    void technicianAvailability_today_returns200() throws Exception {
        TechnicianDocument tech = new TechnicianDocument();
        tech.setId("tech-1");
        tech.setName("Alice");
        tech.setCurrentTaskCount(2);
        tech.setMaxConcurrentTasks(4);
        when(technicianRepository.findActive()).thenReturn(List.of(tech));
        when(technicianRepository.calendarFor("tech-1")).thenReturn(List.of());

        mockMvc.perform(get("/api/v1/dispatch/technicians/availability"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].technicianId").value("tech-1"))
                .andExpect(jsonPath("$[0].utilizationPct").value(50.0));
    }

    @Test
    void technicianAvailability_withDate_filtersCalendarEntries() throws Exception {
        TechnicianDocument tech = new TechnicianDocument();
        tech.setId("tech-2");
        tech.setName("Carol");
        tech.setCurrentTaskCount(1);
        tech.setMaxConcurrentTasks(3);
        when(technicianRepository.findActive()).thenReturn(List.of(tech));
        // Calendar entry in the requested day
        when(technicianRepository.calendarFor("tech-2"))
                .thenReturn(List.of(java.util.Map.of(
                        "start", "2026-06-15T09:00:00Z",
                        "end", "2026-06-15T10:00:00Z")));

        mockMvc.perform(get("/api/v1/dispatch/technicians/availability").param("date", "2026-06-15"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].calendarEntries").isArray())
                .andExpect(jsonPath("$[0].calendarEntries[0].start").value("2026-06-15T09:00:00Z"));
    }
}
