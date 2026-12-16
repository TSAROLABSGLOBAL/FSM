package com.wfm.integrated.integration.crm.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wfm.integrated.common.web.GlobalExceptionHandler;
import com.wfm.integrated.integration.crm.CrmCallbackClient;
import com.wfm.integrated.integration.crm.CrmToTmf621Translator;
import com.wfm.integrated.integration.crm.CrmTroubleTicketStatusService;
import com.wfm.integrated.integration.crm.repository.CrmIntegrationEventRepository;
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

@WebMvcTest(controllers = CrmTroubleTicketWebhookController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import({GlobalExceptionHandler.class, WebMvcTestSupport.class})
class CrmTroubleTicketWebhookControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private CrmToTmf621Translator translator;

    @MockBean
    private Tmf621TroubleTicketService troubleTicketService;

    @MockBean
    private CrmCallbackClient callbackClient;

    @MockBean
    private CrmIntegrationEventRepository eventRepository;

    @MockBean
    private CrmTroubleTicketStatusService ticketStatusService;

    @Test
    void onTroubleTicketCreated_returns202() throws Exception {
        TroubleTicket request =
                new TroubleTicket(
                        null,
                        null,
                        "CRM-TT-1",
                        "Outage",
                        "Cannot connect",
                        "BroadbandOutage",
                        "Major",
                        "High",
                        null,
                        null,
                        null,
                        null,
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of());
        TroubleTicket created =
                new TroubleTicket(
                        "tt-1",
                        "/tmf-api/troubleTicket/v4/troubleTicket/tt-1",
                        "CRM-TT-1",
                        "Outage",
                        "Cannot connect",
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
                        List.of());

        when(translator.translate(any())).thenReturn(request);
        when(troubleTicketService.createFromCrm(eq("CRM-TT-1"), eq(request), eq("default"), eq(true), any()))
                .thenReturn(created);

        mockMvc.perform(
                        post("/integration/crm/troubleTickets")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                        {
                                          "eventType": "troubleTicketCreated",
                                          "crmTicketId": "CRM-TT-1",
                                          "ticketType": "BroadbandOutage",
                                          "description": "Cannot connect"
                                        }
                                        """))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.troubleTicketId").value("tt-1"))
                .andExpect(jsonPath("$.workOrderId").value("wo-1"));

        verify(callbackClient).recordInboundEvent(eq("troubleTicketCreated"), eq("CRM-TT-1"), any(), any());
    }
}
