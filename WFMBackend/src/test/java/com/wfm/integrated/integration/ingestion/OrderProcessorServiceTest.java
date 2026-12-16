package com.wfm.integrated.integration.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class OrderProcessorServiceTest {

    @Mock
    private XmlOrderParser xmlOrderParser;

    private ExtractionRulesEngine extractionRulesEngine;
    private OrderProcessorService service;

    @BeforeEach
    void setUp() throws Exception {
        extractionRulesEngine = new ExtractionRulesEngine(new ObjectMapper());
        extractionRulesEngine.loadRules();
        service = new OrderProcessorService(xmlOrderParser, extractionRulesEngine, new ObjectMapper());
    }

    @Test
    void processOrder_jsonPayload_identifiesProcessesAndTasks() {
        String json =
                """
                {
                  "category": "FiberFeasibility",
                  "priority": "high",
                  "serviceOrderItem": [
                    {
                      "id": "item-1",
                      "service": {
                        "category": "Fiber",
                        "serviceType": "Install"
                      }
                    }
                  ],
                  "location": { "lat": 41.9, "lon": -87.65 }
                }
                """;

        Map<String, Object> result = service.processOrder(json, "JSON", "default");

        assertThat(result.get("payload_type")).isEqualTo("JSON");
        assertThat((List<?>) result.get("identified_processes")).hasSize(1);
        assertThat((List<?>) result.get("identified_tasks")).hasSize(1);
        assertThat(result.get("priority")).isEqualTo("high");
        assertThat(result.get("location")).isEqualTo(Map.of("lat", 41.9, "lon", -87.65));
    }

    @Test
    void processOrder_invalidJson_throws() {
        assertThatThrownBy(() -> service.processOrder("{not-json", "JSON", "default"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid JSON");
    }
}
