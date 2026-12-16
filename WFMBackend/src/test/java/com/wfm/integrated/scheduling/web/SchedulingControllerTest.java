package com.wfm.integrated.scheduling.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wfm.integrated.common.web.GlobalExceptionHandler;
import com.wfm.integrated.scheduling.domain.AppointmentDocument;
import com.wfm.integrated.scheduling.service.SchedulingAnalyticsService;
import com.wfm.integrated.scheduling.service.SchedulingAnalyticsService.SchedulingKpiResult;
import com.wfm.integrated.scheduling.service.SchedulingService;
import com.wfm.integrated.testsupport.WebMvcTestSupport;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = SchedulingController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import({GlobalExceptionHandler.class, WebMvcTestSupport.class})
class SchedulingControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private SchedulingService schedulingService;

    @MockBean
    private SchedulingAnalyticsService analyticsService;

    @Test
    void health_returns200() throws Exception {
        mockMvc.perform(get("/api/v1/scheduling/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("healthy"));
    }

    @Test
    void listAppointments_returns200() throws Exception {
        when(schedulingService.listAppointments(isNull(), isNull(), eq(500)))
                .thenReturn(List.of());

        mockMvc.perform(get("/api/v1/appointments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());
    }

    @Test
    void listAppointments_withState_filtersResults() throws Exception {
        AppointmentDocument appt = new AppointmentDocument();
        appt.setId("a1");
        appt.setState("pending");
        when(schedulingService.listAppointments(eq("pending"), isNull(), anyInt()))
                .thenReturn(List.of(appt));

        mockMvc.perform(get("/api/v1/appointments").param("state", "pending"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("a1"));
    }

    @Test
    void listTechnicians_returns200() throws Exception {
        when(schedulingService.listTechnicians(isNull()))
                .thenReturn(List.of(Map.of("id", "t1", "name", "Alice")));

        mockMvc.perform(get("/api/v1/technicians"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("t1"));
    }

    @Test
    void getConfig_returns200() throws Exception {
        when(schedulingService.getSchedulingConfig())
                .thenReturn(Map.of("avgSpeedKmh", 40.0, "maxDistance", 12.0));

        mockMvc.perform(get("/api/v1/config/scheduling"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.avgSpeedKmh").value(40.0));
    }

    @Test
    void schedulingAnalytics_defaultRange_returns200() throws Exception {
        SchedulingKpiResult kpi = new SchedulingKpiResult(95.0, 72.5, 1.8, 88.0, Map.of("high", 3L));
        when(analyticsService.computeKpis(any(), any(), anyString())).thenReturn(kpi);

        mockMvc.perform(get("/api/v1/analytics/scheduling"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slaCompliancePct").value(95.0))
                .andExpect(jsonPath("$.technicianUtilizationPct").value(72.5));
    }

    @Test
    void schedulingAnalytics_withDateRange_passesParamsToService() throws Exception {
        SchedulingKpiResult kpi = new SchedulingKpiResult(80.0, 60.0, 2.5, 75.0, Map.of());
        when(analyticsService.computeKpis(any(), any(), anyString())).thenReturn(kpi);

        mockMvc.perform(get("/api/v1/analytics/scheduling")
                        .param("from", "2026-05-01T00:00:00Z")
                        .param("to", "2026-06-01T00:00:00Z"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slaCompliancePct").value(80.0));
    }

    @Test
    void suggestions_returns200() throws Exception {
        when(schedulingService.getSuggestions("appt-1", 5))
                .thenReturn(List.of(Map.of("technicianId", "t1", "score", 90.0)));

        mockMvc.perform(get("/api/v1/appointments/appt-1/suggestions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].technicianId").value("t1"));
    }
}
