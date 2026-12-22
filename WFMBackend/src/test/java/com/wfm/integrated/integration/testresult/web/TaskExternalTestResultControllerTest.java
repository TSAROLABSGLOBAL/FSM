package com.wfm.integrated.integration.testresult.web;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.common.web.GlobalExceptionHandler;
import com.wfm.integrated.integration.testresult.ExternalTestResultService;
import com.wfm.integrated.integration.testresult.dto.TestResultDtos.LinkStatus;
import com.wfm.integrated.integration.testresult.dto.TestResultDtos.TestMeasurement;
import com.wfm.integrated.integration.testresult.dto.TestResultDtos.TestResultResponse;
import com.wfm.integrated.testsupport.WebMvcTestSupport;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = TaskExternalTestResultController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import({GlobalExceptionHandler.class, WebMvcTestSupport.class})
class TaskExternalTestResultControllerTest {

    private static final String TASK_ID = "bbbbbbbbbbbbbbbbbbbbbbbb";
    private static final Instant RECEIVED_AT = Instant.parse("2026-12-17T14:33:10.512Z");

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private ExternalTestResultService service;

    @Test
    void listByTask_returnsArrayWithMeasurements() throws Exception {
        when(service.listByTaskId(TASK_ID)).thenReturn(List.of(response()));

        mockMvc.perform(get("/task-instances/" + TASK_ID + "/test-results"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].taskId").value(TASK_ID))
                .andExpect(jsonPath("$[0].testType").value("OTDR"))
                .andExpect(jsonPath("$[0].results[0].name").value("spliceLoss"))
                .andExpect(jsonPath("$[0].results[0].value").value(0.12))
                .andExpect(jsonPath("$[0].history").doesNotExist());
    }

    @Test
    void listByTask_empty_returnsEmptyArray() throws Exception {
        when(service.listByTaskId(TASK_ID)).thenReturn(List.of());

        mockMvc.perform(get("/task-instances/" + TASK_ID + "/test-results"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void listByTask_unknownTask_returnsNotFound() throws Exception {
        when(service.listByTaskId("missing")).thenThrow(new ResourceNotFoundException("Task not found: missing"));

        mockMvc.perform(get("/task-instances/missing/test-results"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Task not found: missing"));
    }

    @Test
    void latestByTask_returnsSingleResultWithMeasurements() throws Exception {
        when(service.latestByTaskId(TASK_ID)).thenReturn(response());

        mockMvc.perform(get("/task-instances/" + TASK_ID + "/test-results/latest"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.taskId").value(TASK_ID))
                .andExpect(jsonPath("$.testType").value("OTDR"))
                .andExpect(jsonPath("$.results[0].name").value("spliceLoss"))
                .andExpect(jsonPath("$.results[0].value").value(0.12))
                .andExpect(jsonPath("$.history").doesNotExist());
    }

    @Test
    void latestByTask_noResults_returnsNotFound() throws Exception {
        when(service.latestByTaskId(TASK_ID))
                .thenThrow(new ResourceNotFoundException("No test result found for task: " + TASK_ID));

        mockMvc.perform(get("/task-instances/" + TASK_ID + "/test-results/latest"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("No test result found for task: " + TASK_ID));
    }

    @Test
    void latestByTask_unknownTask_returnsNotFound() throws Exception {
        when(service.latestByTaskId("missing")).thenThrow(new ResourceNotFoundException("Task not found: missing"));

        mockMvc.perform(get("/task-instances/missing/test-results/latest"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Task not found: missing"));
    }

    private static TestResultResponse response() {
        return new TestResultResponse(
                "6762b3a1d4e5f60718293a4b",
                "OTDR-1",
                "EXFO-TestCloud",
                "wo-1",
                "OSM-1",
                TASK_ID,
                "OTDR",
                "fiber_acceptance_test",
                "otdr",
                "passed",
                LinkStatus.LINKED,
                RECEIVED_AT.minusSeconds(60),
                RECEIVED_AT,
                null,
                "corr-1",
                List.of(new TestMeasurement("spliceLoss", 0.12, "dB", BigDecimal.ZERO, new BigDecimal("0.3"), "passed")),
                null,
                null,
                Map.of(),
                "attached",
                "none",
                null,
                null);
    }
}
