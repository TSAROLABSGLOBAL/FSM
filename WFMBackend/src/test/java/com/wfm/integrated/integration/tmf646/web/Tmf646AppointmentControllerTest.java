package com.wfm.integrated.integration.tmf646.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wfm.integrated.common.web.GlobalExceptionHandler;
import com.wfm.integrated.integration.tmf646.Tmf646AppointmentService;
import com.wfm.integrated.integration.tmf646.dto.Tmf646Dtos.Appointment;
import com.wfm.integrated.integration.tmf646.dto.Tmf646Dtos.SearchTimeSlot;
import com.wfm.integrated.integration.tmf646.dto.Tmf646Dtos.TimePeriod;
import com.wfm.integrated.integration.tmf646.dto.Tmf646Dtos.TimeSlot;
import com.wfm.integrated.testsupport.WebMvcTestSupport;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = Tmf646AppointmentController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import({GlobalExceptionHandler.class, WebMvcTestSupport.class})
class Tmf646AppointmentControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private Tmf646AppointmentService service;

    @Test
    void searchTimeSlot_returns201() throws Exception {
        when(service.searchTimeSlot(any()))
                .thenReturn(
                        new SearchTimeSlot(
                                "search-1",
                                "/tmf-api/appointment/v4/searchTimeSlot/search-1",
                                "2026-07-12T12:00:00Z",
                                "success",
                                List.of(
                                        new TimeSlot(
                                                "slot-1",
                                                null,
                                                null,
                                                new TimePeriod(
                                                        "2026-07-15T14:00:00Z", "2026-07-15T15:00:00Z"))),
                                null,
                                null,
                                null,
                                null,
                                "done"));

        mockMvc.perform(
                        post("/tmf-api/appointment/v4/searchTimeSlot")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                        {
                                          "relatedPlace": {
                                            "name": "233 S Wacker Dr, Chicago",
                                            "role": "AppointmentPlace",
                                            "geographicLocation": { "latitude": 41.878876, "longitude": -87.635915 }
                                          },
                                          "requestedTimeSlot": [{
                                            "validFor": {
                                              "startDateTime": "2026-07-15T08:00:00Z",
                                              "endDateTime": "2026-07-17T18:00:00Z"
                                            }
                                          }]
                                        }
                                        """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value("search-1"))
                .andExpect(jsonPath("$.availableTimeSlot[0].id").value("slot-1"));

        verify(service).searchTimeSlot(any());
    }

    @Test
    void createAppointment_returns201() throws Exception {
        when(service.createAppointment(any(), eq(true), eq("default"), any()))
                .thenReturn(
                        new Appointment(
                                "appt-1",
                                "/tmf-api/appointment/v4/appointment/appt-1",
                                "orderDeliveryIntervention",
                                "2026-07-12T12:00:00Z",
                                "Install appointment",
                                "CRM-APPT-1",
                                null,
                                null,
                                null,
                                null,
                                null,
                                "confirmed",
                                new TimePeriod("2026-07-15T14:00:00Z", "2026-07-15T15:00:00Z")));

        mockMvc.perform(
                        post("/tmf-api/appointment/v4/appointment?auto_assign=true")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                        {
                                          "externalId": "CRM-APPT-1",
                                          "description": "Install appointment",
                                          "validFor": {
                                            "startDateTime": "2026-07-15T14:00:00Z",
                                            "endDateTime": "2026-07-15T15:00:00Z"
                                          },
                                          "relatedPlace": {
                                            "name": "233 S Wacker Dr, Chicago",
                                            "geographicLocation": { "latitude": 41.878876, "longitude": -87.635915 }
                                          }
                                        }
                                        """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value("appt-1"))
                .andExpect(jsonPath("$.status").value("confirmed"));

        verify(service).createAppointment(any(), eq(true), eq("default"), any());
    }

    @Test
    void getAppointment_returns200() throws Exception {
        when(service.getAppointment("appt-1"))
                .thenReturn(
                        new Appointment(
                                "appt-1",
                                "/tmf-api/appointment/v4/appointment/appt-1",
                                null,
                                null,
                                null,
                                "CRM-APPT-1",
                                null,
                                null,
                                null,
                                null,
                                null,
                                "confirmed",
                                new TimePeriod("2026-07-15T14:00:00Z", "2026-07-15T15:00:00Z")));

        mockMvc.perform(get("/tmf-api/appointment/v4/appointment/appt-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.externalId").value("CRM-APPT-1"));
    }

    @Test
    void patchAndDelete_delegateToService() throws Exception {
        when(service.patchAppointment(eq("appt-1"), any(), any()))
                .thenReturn(
                        new Appointment(
                                "appt-1",
                                "/tmf-api/appointment/v4/appointment/appt-1",
                                null,
                                null,
                                null,
                                "CRM-APPT-1",
                                null,
                                null,
                                null,
                                null,
                                null,
                                "cancelled",
                                new TimePeriod("2026-07-15T14:00:00Z", "2026-07-15T15:00:00Z")));

        mockMvc.perform(
                        patch("/tmf-api/appointment/v4/appointment/appt-1")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"status\":\"cancelled\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("cancelled"));

        mockMvc.perform(delete("/tmf-api/appointment/v4/appointment/appt-1"))
                .andExpect(status().isNoContent());

        verify(service).deleteAppointment(eq("appt-1"), any());
    }
}
