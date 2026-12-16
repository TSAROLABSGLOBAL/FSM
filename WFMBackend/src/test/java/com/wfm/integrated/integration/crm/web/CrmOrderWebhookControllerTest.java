package com.wfm.integrated.integration.crm.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wfm.integrated.common.web.GlobalExceptionHandler;
import com.wfm.integrated.integration.crm.CrmCallbackClient;
import com.wfm.integrated.integration.crm.CrmOrderStatusService;
import com.wfm.integrated.integration.crm.CrmToTmf697Translator;
import com.wfm.integrated.integration.crm.repository.CrmIntegrationEventRepository;
import com.wfm.integrated.integration.tmf697.Tmf697WorkOrderService;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.Place;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.Work;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.WorkOrder;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.WorkOrderItem;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.WorkSpecification;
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

@WebMvcTest(controllers = CrmOrderWebhookController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import({GlobalExceptionHandler.class, WebMvcTestSupport.class})
class CrmOrderWebhookControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private CrmToTmf697Translator translator;

    @MockBean
    private Tmf697WorkOrderService workOrderService;

    @MockBean
    private CrmCallbackClient callbackClient;

    @MockBean
    private CrmIntegrationEventRepository eventRepository;

    @MockBean
    private CrmOrderStatusService orderStatusService;

    @Test
    void onOrderCreated_returnsAccepted() throws Exception {
        WorkOrder tmfRequest =
                new WorkOrder(
                        null,
                        null,
                        "install",
                        "CRM-ORD-1",
                        "2",
                        null,
                        null,
                        List.of(
                                new WorkOrderItem(
                                        "1",
                                        "item",
                                        "add",
                                        null,
                                        new Work(
                                                "install",
                                                new WorkSpecification("1", "BroadbandInstallation"),
                                                List.of(new Place("InstallationPlace", "123 Main", null)),
                                                List.of()))),
                        List.of());

        when(translator.translate(any())).thenReturn(tmfRequest);
        when(workOrderService.createFromCrm(anyString(), any(), eq("default"), eq(true), any()))
                .thenReturn(
                        new WorkOrder(
                                "wo-99",
                                "/tmf-api/workOrderManagement/v4/workOrder/wo-99",
                                "install",
                                "CRM-ORD-1",
                                "2",
                                "acknowledged",
                                null,
                                List.of(),
                                List.of()));

        mockMvc.perform(
                        post("/integration/crm/orders")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                        {
                                          "eventType": "orderCreated",
                                          "crmOrderId": "CRM-ORD-1",
                                          "product": "BroadbandInstallation",
                                          "customerName": "Jane Doe"
                                        }
                                        """))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.workOrderId").value("wo-99"));

        verify(callbackClient).recordInboundEvent(eq("orderCreated"), eq("CRM-ORD-1"), any(), any());
        verify(workOrderService).createFromCrm(eq("CRM-ORD-1"), any(), eq("default"), eq(true), any());
    }
}
