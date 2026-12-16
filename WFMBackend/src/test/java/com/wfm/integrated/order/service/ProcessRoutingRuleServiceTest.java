package com.wfm.integrated.order.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.order.domain.ProcessRoutingRule;
import com.wfm.integrated.order.repository.ProcessRoutingRuleRepository;
import com.wfm.integrated.order.web.dto.ProcessRoutingRuleRequest;
import com.wfm.integrated.order.web.dto.ProcessRoutingRuleResponse;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ProcessRoutingRuleServiceTest {

    @Mock
    private ProcessRoutingRuleRepository repository;

    private ProcessRoutingRuleService service;

    @BeforeEach
    void setUp() {
        service = new ProcessRoutingRuleService(repository);
    }

    @Test
    void listAll_returnsMappedResponses() {
        when(repository.findAll()).thenReturn(List.of(sampleRule("id-1", "fiber:installation")));
        List<ProcessRoutingRuleResponse> result = service.listAll();
        assertThat(result).hasSize(1);
        assertThat(result.get(0).orderType()).isEqualTo("fiber:installation");
        assertThat(result.get(0).categories()).containsExactly("broadband");
    }

    @Test
    void findAllEnabled_delegatesToRepository() {
        ProcessRoutingRule rule = sampleRule("id-1", "hvac:maintenance");
        when(repository.findAllEnabled()).thenReturn(List.of(rule));
        List<ProcessRoutingRule> result = service.findAllEnabled();
        assertThat(result).containsExactly(rule);
    }

    @Test
    void getById_found() {
        when(repository.findById("id-1")).thenReturn(Optional.of(sampleRule("id-1", "fiber:installation")));
        ProcessRoutingRuleResponse response = service.getById("id-1");
        assertThat(response.id()).isEqualTo("id-1");
        assertThat(response.enabled()).isTrue();
    }

    @Test
    void getById_missing_throws() {
        when(repository.findById("missing")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.getById("missing"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void create_savesAndReturnsResponse() {
        ProcessRoutingRuleRequest request = new ProcessRoutingRuleRequest(
                "solar:panel_install",
                null,
                List.of("solar"),
                List.of("solar"),
                List.of("panel_install"),
                true);
        ProcessRoutingRule saved = new ProcessRoutingRule();
        saved.setId("new-id");
        saved.setOrderType("solar:panel_install");
        saved.setProcessKey("solar_panel_install");
        saved.setCategories(new String[]{"solar"});
        saved.setServiceTypes(new String[]{"solar"});
        saved.setSubtypes(new String[]{"panel_install"});
        saved.setEnabled(true);
        saved.setCreatedAt(Instant.now());
        saved.setUpdatedAt(Instant.now());
        when(repository.save(any(ProcessRoutingRule.class))).thenReturn(saved);

        ProcessRoutingRuleResponse response = service.create(request);

        assertThat(response.orderType()).isEqualTo("solar:panel_install");
        assertThat(response.categories()).containsExactly("solar");
    }

    @Test
    void create_nullEnabled_defaultsToTrue() {
        ProcessRoutingRuleRequest request = new ProcessRoutingRuleRequest(
                "solar:panel_install", null, List.of("solar"), List.of("solar"), List.of("panel_install"), null);
        ProcessRoutingRule saved = sampleRule("x", "solar:panel_install");
        when(repository.save(any(ProcessRoutingRule.class))).thenReturn(saved);

        service.create(request);

        verify(repository).save(any(ProcessRoutingRule.class));
    }

    @Test
    void update_modifiesExistingRule() {
        ProcessRoutingRule existing = sampleRule("id-1", "fiber:installation");
        when(repository.findById("id-1")).thenReturn(Optional.of(existing));
        when(repository.save(any(ProcessRoutingRule.class))).thenReturn(existing);

        ProcessRoutingRuleRequest request = new ProcessRoutingRuleRequest(
                "fiber:installation",
                "fiber_feasibility_check",
                List.of("broadband"),
                List.of("fiber"),
                List.of("installation", "ont"),
                true);
        ProcessRoutingRuleResponse response = service.update("id-1", request);

        assertThat(response).isNotNull();
        verify(repository).save(existing);
    }

    @Test
    void update_missing_throws() {
        when(repository.findById("missing")).thenReturn(Optional.empty());
        ProcessRoutingRuleRequest request = new ProcessRoutingRuleRequest(
                "fiber:installation",
                "fiber_feasibility_check",
                List.of("broadband"),
                List.of("fiber"),
                List.of("installation"),
                true);
        assertThatThrownBy(() -> service.update("missing", request))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void delete_removesRule() {
        ProcessRoutingRule rule = sampleRule("id-1", "fiber:installation");
        when(repository.findById("id-1")).thenReturn(Optional.of(rule));

        service.delete("id-1");

        verify(repository).delete(rule);
    }

    @Test
    void delete_missing_throws() {
        when(repository.findById("missing")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.delete("missing"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void toResponse_nullArrays_returnsEmptyLists() {
        ProcessRoutingRule rule = new ProcessRoutingRule();
        rule.setId("id-null");
        rule.setOrderType("test:type");
        rule.setProcessKey("test_type");
        rule.setEnabled(true);
        when(repository.findAll()).thenReturn(List.of(rule));

        List<ProcessRoutingRuleResponse> result = service.listAll();
        assertThat(result.get(0).categories()).isEmpty();
        assertThat(result.get(0).serviceTypes()).isEmpty();
        assertThat(result.get(0).subtypes()).isEmpty();
    }

    private static ProcessRoutingRule sampleRule(String id, String orderType) {
        ProcessRoutingRule rule = new ProcessRoutingRule();
        rule.setId(id);
        rule.setOrderType(orderType);
        rule.setProcessKey(orderType.replace(':', '_'));
        rule.setCategories(new String[]{"broadband"});
        rule.setServiceTypes(new String[]{"fiber"});
        rule.setSubtypes(new String[]{"installation"});
        rule.setEnabled(true);
        rule.setCreatedAt(Instant.now());
        rule.setUpdatedAt(Instant.now());
        return rule;
    }
}
