package com.wfm.integrated.integration.tmf697.web;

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
import com.wfm.integrated.integration.tmf697.Tmf697WorkOrderService;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.Place;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.Work;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.WorkOrder;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.WorkOrderItem;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.WorkSpecification;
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

@WebMvcTest(controllers = Tmf697WorkOrderController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import({GlobalExceptionHandler.class, WebMvcTestSupport.class})
class Tmf697WorkOrderControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private Tmf697WorkOrderService service;

    @Test
    void createWorkOrder_returns201() throws Exception {
        when(service.create(any(), eq("default"), eq(true), any()))
                .thenReturn(
                        new WorkOrder(
                                "wo-1",
                                "/tmf-api/workOrderManagement/v4/workOrder/wo-1",
                                "install",
                                "CRM-1",
                                "2",
                                "acknowledged",
                                null,
                                List.of(),
                                List.of()));

        mockMvc.perform(
                        post("/tmf-api/workOrderManagement/v4/workOrder")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                        {
                                          "description": "FTTH install",
                                          "externalId": "CRM-1",
                                          "workOrderItem": [{
                                            "id": "1",
                                            "action": "add",
                                            "work": {
                                              "workSpecification": { "name": "BroadbandInstallation" },
                                              "place": [{ "role": "InstallationPlace", "name": "123 Main" }]
                                            }
                                          }]
                                        }
                                        """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value("wo-1"));

        verify(service).create(any(), eq("default"), eq(true), any());
    }
}
