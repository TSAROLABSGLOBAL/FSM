package com.wfm.integrated.order.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.wfm.integrated.order.domain.ProcessRoutingRule;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ProcessKeyResolverTest {

    @Mock
    private ProcessRoutingRuleService routingRuleService;

    private ProcessKeyResolver resolver;

    @BeforeEach
    void setUp() {
        resolver = new ProcessKeyResolver(routingRuleService);
    }

    @Test
    void resolveFromPayload_readsServiceOrderItemAndReturnsProcessKey() {
        ProcessRoutingRule rule = new ProcessRoutingRule();
        rule.setOrderType("fiber:installation");
        rule.setProcessKey("fsm_activity_routed");
        rule.setCategories(new String[] {"broadband", "broadbandinstallation"});
        rule.setServiceTypes(new String[] {"fiber", "install"});
        rule.setSubtypes(new String[] {"installation", "field"});
        rule.setEnabled(true);
        when(routingRuleService.findAllEnabled()).thenReturn(List.of(rule));

        Map<String, Object> payload =
                Map.of(
                        "category",
                        "BroadbandInstallation",
                        "serviceOrderItem",
                        List.of(
                                Map.of(
                                        "service",
                                        Map.of(
                                                "category",
                                                "BroadbandInstallation",
                                                "serviceType",
                                                "Install",
                                                "serviceSubtype",
                                                "field"))));

        Optional<String> key = resolver.resolveFromPayload(payload);

        assertThat(key).contains("fsm_activity_routed");
    }

    @Test
    void normalizeIdentifiedProcessId_mapsFiberAliases() {
        assertThat(resolver.normalizeIdentifiedProcessId("FiberFeasibility"))
                .isEqualTo("fsm_activity_routed");
        assertThat(resolver.normalizeIdentifiedProcessId("BroadbandInstallation"))
                .isEqualTo("fsm_activity_routed");
        assertThat(resolver.normalizeIdentifiedProcessId("fiber_install_full"))
                .isEqualTo("fsm_activity_routed");
        assertThat(resolver.normalizeIdentifiedProcessId("OntCpeFailure"))
                .isEqualTo("fiber_equipment_replacement");
        assertThat(resolver.normalizeIdentifiedProcessId("EquipmentFault"))
                .isEqualTo("fiber_equipment_replacement");
        assertThat(resolver.normalizeIdentifiedProcessId("equipment_replacement"))
                .isEqualTo("fiber_equipment_replacement");
    }

    @Test
    void resolveFromPayload_routesOntCpeFailureToEquipmentReplacement() {
        ProcessRoutingRule rule = new ProcessRoutingRule();
        rule.setOrderType("fiber:equipment_replacement");
        rule.setProcessKey("fiber_equipment_replacement");
        rule.setCategories(new String[] {"ontcpefailure", "equipmentfault"});
        rule.setServiceTypes(new String[] {"fiber", "fault", "install"});
        rule.setSubtypes(new String[] {"replacement", "fault", "field"});
        rule.setEnabled(true);
        when(routingRuleService.findAllEnabled()).thenReturn(List.of(rule));

        Map<String, Object> payload =
                Map.of(
                        "category",
                        "OntCpeFailure",
                        "serviceOrderItem",
                        List.of(
                                Map.of(
                                        "service",
                                        Map.of(
                                                "category",
                                                "OntCpeFailure",
                                                "serviceType",
                                                "Fault",
                                                "serviceSubtype",
                                                "replacement"))));

        Optional<String> key = resolver.resolveFromPayload(payload);

        assertThat(key).contains("fiber_equipment_replacement");
    }
}
