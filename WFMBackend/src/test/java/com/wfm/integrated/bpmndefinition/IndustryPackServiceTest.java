package com.wfm.integrated.bpmndefinition;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.wfm.integrated.bpmndefinition.BpmnProcessDefinitionDtos.CreateRequest;
import com.wfm.integrated.bpmndefinition.BpmnProcessDefinitionDtos.DefinitionResponse;
import com.wfm.integrated.bpmndefinition.IndustryPackDtos.InstallRequest;
import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.common.exception.ResourceNotFoundException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class IndustryPackServiceTest {

    @Mock
    private IndustryPackCatalog catalog;

    @Mock
    private BpmnProcessDefinitionService definitionService;

    @Mock
    private BpmnProcessDefinitionRepository definitionRepository;

    private IndustryPackService service;

    @BeforeEach
    void setUp() {
        service = new IndustryPackService(catalog, definitionService, definitionRepository);
    }

    @Test
    void listPacks_mapsSummaries() {
        when(catalog.list())
                .thenReturn(
                        List.of(
                                new IndustryPackDescriptor(
                                        "telco_fiber",
                                        "Telco",
                                        "desc",
                                        "telco",
                                        "1.0",
                                        true,
                                        List.of(new IndustryPackDescriptor.Role("field_engineer", "Field")),
                                        List.of(
                                                new IndustryPackDescriptor.PackProcess(
                                                        "fsm_activity_routed",
                                                        "Routed",
                                                        "d",
                                                        "bpmn/x.bpmn",
                                                        List.of("pack"))))));

        var list = service.listPacks();
        assertThat(list).hasSize(1);
        assertThat(list.get(0).id()).isEqualTo("telco_fiber");
        assertThat(list.get(0).processCount()).isEqualTo(1);
        assertThat(list.get(0).available()).isTrue();
    }

    @Test
    void install_unavailablePack_throws() {
        when(catalog.require("roofing"))
                .thenReturn(
                        new IndustryPackDescriptor(
                                "roofing", "Roofing", "d", "roofing", "0.1", false, List.of(), List.of()));

        assertThatThrownBy(
                        () ->
                                service.install(
                                        "roofing", "default", new InstallRequest(false, null, "demo")))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("not available");
    }

    @Test
    void install_clonesDefinitionsAsDraft() {
        IndustryPackDescriptor pack =
                new IndustryPackDescriptor(
                        "telco_fiber",
                        "Telco",
                        "desc",
                        "telco",
                        "1.0",
                        true,
                        List.of(new IndustryPackDescriptor.Role("field_engineer", "Field")),
                        List.of(
                                new IndustryPackDescriptor.PackProcess(
                                        "fsm_activity_routed",
                                        "Activity routed",
                                        "desc",
                                        "bpmn/fsm-activity-routed.bpmn",
                                        List.of("telco"))));
        when(catalog.require("telco_fiber")).thenReturn(pack);
        when(catalog.readBpmnResource("bpmn/fsm-activity-routed.bpmn")).thenReturn("<bpmn/>");
        when(definitionRepository.findFirstByTenantIdAndProcessKeyAndStatus(any(), any(), any()))
                .thenReturn(Optional.empty());

        DefinitionResponse created =
                new DefinitionResponse(
                        "def-1",
                        "acme",
                        "Activity routed",
                        "desc",
                        "fsm_activity_routed",
                        "<bpmn/>",
                        "1.0",
                        "telco",
                        List.of("telco", "pack"),
                        "draft",
                        List.of(),
                        Map.of("industryPackId", "telco_fiber"),
                        Map.of(),
                        "demo",
                        null,
                        Instant.now(),
                        Instant.now());
        when(definitionService.create(any(), eq("acme"))).thenReturn(created);

        var resp =
                service.install("telco_fiber", "acme", new InstallRequest(false, null, "demo"));

        assertThat(resp.packId()).isEqualTo("telco_fiber");
        assertThat(resp.deployed()).isFalse();
        assertThat(resp.definitions()).hasSize(1);

        ArgumentCaptor<CreateRequest> captor = ArgumentCaptor.forClass(CreateRequest.class);
        verify(definitionService).create(captor.capture(), eq("acme"));
        CreateRequest req = captor.getValue();
        assertThat(req.processKey()).isEqualTo("fsm_activity_routed");
        assertThat(req.category()).isEqualTo("telco");
        assertThat(req.metadata()).containsEntry("industryPackId", "telco_fiber");
        assertThat(req.tags()).contains("pack", "telco_fiber");
    }

    @Test
    void install_missingPack_throws() {
        when(catalog.require("nope")).thenThrow(new ResourceNotFoundException("missing"));
        assertThatThrownBy(() -> service.install("nope", "default", null))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
