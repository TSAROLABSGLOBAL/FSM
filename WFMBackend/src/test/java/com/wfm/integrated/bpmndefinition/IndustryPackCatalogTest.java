package com.wfm.integrated.bpmndefinition;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class IndustryPackCatalogTest {

    @Test
    void loadsClasspathPacksIncludingTelco() {
        IndustryPackCatalog catalog = new IndustryPackCatalog(new ObjectMapper());
        assertThat(catalog.packIds()).contains("telco_fiber", "electric_grid", "roofing", "plumbing");

        IndustryPackDescriptor telco = catalog.require("telco_fiber");
        assertThat(telco.available()).isTrue();
        assertThat(telco.processes()).hasSize(2);
        assertThat(telco.processes().get(0).processKey()).isEqualTo("fsm_activity_routed");
        assertThat(telco.processes().get(1).processKey())
                .isEqualTo("fiber_equipment_replacement");

        String xml = catalog.readBpmnResource("bpmn/fsm-activity-routed.bpmn");
        assertThat(xml).isNotBlank().contains("fsm_activity_routed");

        assertThat(catalog.require("roofing").available()).isFalse();
    }
}
