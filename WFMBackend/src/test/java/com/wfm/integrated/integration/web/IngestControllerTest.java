package com.wfm.integrated.integration.web;

import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wfm.integrated.common.web.GlobalExceptionHandler;
import com.wfm.integrated.integration.ingestion.OrderIngestionOrchestrator;
import com.wfm.integrated.order.service.OrderService;
import com.wfm.integrated.testsupport.WebMvcTestSupport;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = IngestController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import({GlobalExceptionHandler.class, WebMvcTestSupport.class})
class IngestControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private OrderIngestionOrchestrator orchestrator;

    @MockBean
    private OrderService orderService;

    @Test
    void ingestXml_returnsSuccess() throws Exception {
        when(orchestrator.processIncomingOrder(anyString(), eq("XML"), eq("OSM"), eq("default"), anyBoolean()))
                .thenReturn(
                        Map.of(
                                "order_id", "ord-1",
                                "external_id", "EXT-1",
                                "status", "in_progress",
                                "processes_created", 1,
                                "tasks_created", 2));

        mockMvc.perform(
                        post("/ingest/xml")
                                .contentType(MediaType.APPLICATION_XML)
                                .param("source", "OSM")
                                .content(
                                        """
                                        <ServiceFeasibilityRequest>
                                          <id>EXT-1</id>
                                          <category>FiberFeasibility</category>
                                        </ServiceFeasibilityRequest>
                                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("in_progress"))
                .andExpect(jsonPath("$.order_id").value("ord-1"));
    }

    @Test
    void ingestOsm_orchestrate_delegatesToOrchestratorWithAutoSchedule() throws Exception {
        when(orchestrator.processIncomingOrder(anyString(), eq("JSON"), eq("OSM"), eq("default"), eq(true)))
                .thenReturn(
                        Map.of(
                                "order_id", "ord-osm-1",
                                "external_id", "OSM-99",
                                "status", "in_progress",
                                "processes_created", 1,
                                "tasks_created", 1));

        mockMvc.perform(
                        post("/ingest/osm")
                                .contentType(MediaType.APPLICATION_JSON)
                                .param("orchestrate", "true")
                                .param("auto_schedule", "true")
                                .content(
                                        """
                                        {
                                          "externalId": "OSM-99",
                                          "category": "FiberFeasibility",
                                          "serviceOrderItem": [
                                            {
                                              "id": "item-1",
                                              "service": { "category": "Fiber", "serviceType": "Install" }
                                            }
                                          ]
                                        }
                                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("in_progress"))
                .andExpect(jsonPath("$.order_id").value("ord-osm-1"))
                .andExpect(jsonPath("$.auto_scheduled").value(true));

        verify(orchestrator).processIncomingOrder(anyString(), eq("JSON"), eq("OSM"), eq("default"), eq(true));
    }
}
