package com.wfm.integrated.integration.tmf621.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wfm.integrated.common.web.GlobalExceptionHandler;
import com.wfm.integrated.integration.tmf621.Tmf621TroubleTicketService;
import com.wfm.integrated.integration.tmf621.dto.Tmf621Dtos.RelatedEntity;
import com.wfm.integrated.integration.tmf621.dto.Tmf621Dtos.TroubleTicket;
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

@WebMvcTest(controllers = Tmf621TroubleTicketController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import({GlobalExceptionHandler.class, WebMvcTestSupport.class})
class Tmf621TroubleTicketControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private Tmf621TroubleTicketService service;

    @Test
    void createTroubleTicket_returns201() throws Exception {
        when(service.create(any(), eq("default"), eq(true), any()))
                .thenReturn(
                        new TroubleTicket(
                                "tt-1",
                                "/tmf-api/troubleTicket/v4/troubleTicket/tt-1",
                                "CRM-TT-1",
                                "Broadband outage",
                                "Customer cannot connect",
                                "BroadbandOutage",
                                "Major",
                                "High",
                                "acknowledged",
                                null,
                                null,
                                null,
                                List.of(),
                                List.of(
                                        new RelatedEntity(
                                                "wo-1",
                                                "/tmf-api/workOrderManagement/v4/workOrder/wo-1",
                                                "workOrder",
                                                "WorkOrder")),
                                List.of(),
                                List.of()));

        mockMvc.perform(
                        post("/tmf-api/troubleTicket/v4/troubleTicket")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                        {
                                          "externalId": "CRM-TT-1",
                                          "name": "Broadband outage",
                                          "description": "Customer cannot connect",
                                          "ticketType": "BroadbandOutage",
                                          "severity": "Major",
                                          "priority": "High"
                                        }
                                        """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value("tt-1"))
                .andExpect(jsonPath("$.relatedEntity[0].id").value("wo-1"));

        verify(service).create(any(), eq("default"), eq(true), any());
    }
}
