package com.wfm.integrated.order.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.wfm.integrated.order.domain.ProcessRoutingRule;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Verifies DB-backed routing rules map order payload fields to BPMN process keys used by
 * triggerProcessIdentification / ingest → executeProcess.
 */
@ExtendWith(MockitoExtension.class)
class OrderTypeRoutingTest {

    @Mock
    private ProcessRoutingRuleService processRoutingRuleService;

    private ProcessKeyResolver processKeyResolver;

    private static final List<ProcessRoutingRule> ALL_RULES =
            List.of(
                    rule(
                            "roofing:inspection_repair",
                            "roofing_inspection_repair",
                            new String[] {"roofing"},
                            new String[] {"roofing"},
                            new String[] {"inspection_repair"}),
                    rule(
                            "roofing:emergency_leak",
                            "roofing_emergency_leak",
                            new String[] {"roofing"},
                            new String[] {"roofing"},
                            new String[] {"emergency_leak"}),
                    rule(
                            "collision:body_repair",
                            "auto_collision_body_repair",
                            new String[] {"automotive"},
                            new String[] {"collision"},
                            new String[] {"body_repair"}),
                    rule(
                            "plumbing:service_repair",
                            "plumbing_service_repair",
                            new String[] {"plumbing"},
                            new String[] {"plumbing"},
                            new String[] {"service_repair"}),
                    rule(
                            "hvac:maintenance",
                            "hvac_maintenance_cycle",
                            new String[] {"hvac"},
                            new String[] {"hvac"},
                            new String[] {"maintenance"}),
                    rule(
                            "electrical:install_or_repair",
                            "electrical_install_repair",
                            new String[] {"electrical"},
                            new String[] {"electrical"},
                            new String[] {"install_or_repair"}),
                    rule(
                            "veterinary:wellness_visit",
                            "veterinary_wellness_visit",
                            new String[] {"veterinary"},
                            new String[] {"veterinary"},
                            new String[] {"wellness_visit"}),
                    rule(
                            "fiber:feasibility",
                            "fsm_activity_routed",
                            new String[] {"broadband", "fiber"},
                            new String[] {"fiber", "broadband"},
                            new String[] {"feasibility"}),
                    rule(
                            "fiber:installation",
                            "fsm_activity_routed",
                            new String[] {"broadband", "broadbandinstallation"},
                            new String[] {"fiber", "broadband", "install"},
                            new String[] {"installation", "ont", "field"}));

    @BeforeEach
    void setUp() {
        processKeyResolver = new ProcessKeyResolver(processRoutingRuleService);
        when(processRoutingRuleService.findAllEnabled()).thenReturn(ALL_RULES);
    }

    @Test
    void resolve_fiberFeasibility() {
        assertThat(
                        processKeyResolver
                                .resolveFromPayload(
                                        Map.of(
                                                "category",
                                                "fiber",
                                                "serviceType",
                                                "broadband",
                                                "serviceSubtype",
                                                "feasibility"))
                                .orElse(null))
                .isEqualTo("fsm_activity_routed");
    }

    @Test
    void resolve_hvacMaintenance() {
        assertThat(
                        processKeyResolver
                                .resolveFromPayload(
                                        Map.of(
                                                "category",
                                                "hvac",
                                                "serviceType",
                                                "hvac",
                                                "serviceSubtype",
                                                "maintenance"))
                                .orElse(null))
                .isEqualTo("hvac_maintenance_cycle");
    }

    @Test
    void resolve_fiberInstallation() {
        assertThat(
                        processKeyResolver
                                .resolveFromPayload(
                                        Map.of(
                                                "category",
                                                "broadband",
                                                "serviceType",
                                                "fiber",
                                                "serviceSubtype",
                                                "installation"))
                                .orElse(null))
                .isEqualTo("fsm_activity_routed");
    }

    @Test
    void resolve_unknown_returnsEmpty() {
        assertThat(processKeyResolver.resolveFromPayload(Map.of("category", "unknown-vertical")))
                .isEmpty();
    }

    @Test
    void resolve_emptyRules_returnsEmpty() {
        when(processRoutingRuleService.findAllEnabled()).thenReturn(List.of());
        assertThat(
                        processKeyResolver.resolveFromPayload(
                                Map.of("category", "broadband", "serviceSubtype", "installation")))
                .isEmpty();
    }

    private static ProcessRoutingRule rule(
            String orderType,
            String processKey,
            String[] categories,
            String[] serviceTypes,
            String[] subtypes) {
        ProcessRoutingRule r = new ProcessRoutingRule();
        r.setOrderType(orderType);
        r.setProcessKey(processKey);
        r.setCategories(categories);
        r.setServiceTypes(serviceTypes);
        r.setSubtypes(subtypes);
        r.setEnabled(true);
        return r;
    }
}
