package com.wfm.integrated.integration.ingestion;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ExtractionRulesEngineTest {

    private ExtractionRulesEngine engine;

    @BeforeEach
    void setUp() throws Exception {
        engine = new ExtractionRulesEngine(new ObjectMapper());
        engine.loadRules();
    }

    @Test
    void identifyProcesses_fromCategory() {
        List<Map<String, Object>> processes =
                engine.identifyProcesses(Map.of("category", "FiberFeasibility"));
        assertThat(processes).hasSize(1);
        assertThat(processes.get(0).get("process_name")).isEqualTo("FiberFeasibility");
    }

    @Test
    void identifyTasks_extractsRequiredSkillsFromServiceCharacteristics() {
        Map<String, Object> item =
                Map.of(
                        "id",
                        "item-1",
                        "service",
                        Map.of(
                                "category",
                                "Fiber",
                                "serviceType",
                                "Install",
                                "serviceCharacteristic",
                                List.of(
                                        Map.of("name", "SplicingRequired", "value", "true"),
                                        Map.of("name", "ConnectionType", "value", "Fiber"))));
        List<Map<String, Object>> tasks =
                engine.identifyTasks(Map.of("serviceOrderItem", List.of(item)));
        assertThat(tasks).hasSize(1);
        assertThat(tasks.get(0).get("task_name")).isEqualTo("Fiber-Install");
        @SuppressWarnings("unchecked")
        List<String> skills = (List<String>) tasks.get(0).get("required_skills");
        assertThat(skills).contains("Install_knowledge", "fiber_splicing", "fiber_installation");
    }
}
