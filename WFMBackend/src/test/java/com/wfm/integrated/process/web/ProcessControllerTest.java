package com.wfm.integrated.process.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wfm.integrated.process.service.ProcessService;
import com.wfm.integrated.testsupport.WebMvcTestSupport;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.ProcessExecutionResponse;
import com.wfm.integrated.security.JwtAuthenticationFilter;
import com.wfm.integrated.security.JwtService;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ProcessController.class)
@AutoConfigureMockMvc(addFilters = false)
@org.springframework.context.annotation.Import(WebMvcTestSupport.class)
class ProcessControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private ProcessService processService;

    @MockBean
    private com.wfm.integrated.process.service.AssignmentAuditService assignmentAuditService;

    @MockBean
    private com.wfm.integrated.process.service.FaultReplacementFlowService faultReplacementFlowService;

    @MockBean
    private com.wfm.integrated.process.service.FaultyDeviceService faultyDeviceService;

    @MockBean
    private JwtAuthenticationFilter jwtAuthenticationFilter;

    @MockBean
    private JwtService jwtService;

    @Test
    void health_ok() throws Exception {
        mockMvc
                .perform(get("/process/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.service").value("process_service"));
    }

    @Test
    void executeProcess_ok() throws Exception {
        when(processService.executeProcess(any(), eq("default")))
                .thenReturn(
                        new ProcessExecutionResponse(
                                "proc-1", "exec-1", "in_progress", List.of("t1"), "ok"));

        mockMvc
                .perform(
                        post("/processes/execute")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                        {"process_id":"fiber","order_id":"o1","input_data":{},"auto_assign_tasks":false}
                                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.process_instance_id").value("proc-1"));

        verify(processService).executeProcess(any(), eq("default"));
    }

    @Test
    void listTaskInstances_emptyOnError() throws Exception {
        when(processService.getTasks(eq("default"), any(Integer.class), any(Integer.class), any()))
                .thenThrow(new RuntimeException("db"));

        mockMvc
                .perform(get("/task-instances"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void getProcessInstancesByOrder_public() throws Exception {
        when(processService.getProcessInstancesByOrder("ORD-1", "default")).thenReturn(List.of());

        mockMvc.perform(get("/orders/ORD-1/process-instances")).andExpect(status().isOk());
    }
}
