package com.wfm.integrated.integration.planning;

import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.config.PlanningIntegrationProperties;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.phase.OperationalPhase;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import com.wfm.integrated.territory.ResolvedTerritory;
import com.wfm.integrated.territory.TerritoryEnrichmentService;
import com.wfm.integrated.testsupport.MockGateway;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.client.RestClient;

@ExtendWith(MockitoExtension.class)
class PlanningCoordinationServiceTest {

    @RegisterExtension
    static final WireMockExtension WM = MockGateway.extension();

    @Mock
    private TaskInstanceRepository taskRepository;

    @Mock
    private PlanningSystem planningSystem;

    @Mock
    private TerritoryEnrichmentService territoryEnrichmentService;

    private PlanningCoordinationService service;

    @BeforeEach
    void setUp() {
        PlanningIntegrationProperties props =
                new PlanningIntegrationProperties(
                        "http",
                        List.of("NETWORK_PLAN"),
                        List.of("planner@wfm.local"),
                        Map.of(
                                "US-IL",
                                "nalini@tsarolabs.com",
                                "US-TX",
                                "planner.texas@tsarolabs.com"),
                        new PlanningIntegrationProperties.Http(
                                WM.baseUrl() + "/planner/notify",
                                "/integration/planner/plan-ready",
                                "WFM Planning Request — {workOrderId}/{taskId}"),
                        true,
                        new PlanningIntegrationProperties.SharepointIngest(true, 30_000L));
        service =
                new PlanningCoordinationService(
                        props, planningSystem, taskRepository, territoryEnrichmentService);
    }

    @Test
    void onTaskCreated_noopProvider_setsPlanningPendingWithoutNotify() {
        PlanningIntegrationProperties noop =
                new PlanningIntegrationProperties(
                        "noop",
                        List.of("NETWORK_PLAN"),
                        List.of("planner@wfm.local"),
                        Map.of(
                                "US-IL",
                                "nalini@tsarolabs.com",
                                "US-TX",
                                "planner.texas@tsarolabs.com"),
                        new PlanningIntegrationProperties.Http(null, "/integration/planner/plan-ready", null),
                        true,
                        new PlanningIntegrationProperties.SharepointIngest(true, 30_000L));
        PlanningCoordinationService noopService =
                new PlanningCoordinationService(
                        noop, planningSystem, taskRepository, territoryEnrichmentService);

        TaskInstanceDocument task = task("t1", "NETWORK_PLAN");
        when(taskRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        noopService.onTaskCreated(task);

        verify(planningSystem, never()).notifyPlanningRequired(any());
        verify(taskRepository).save(task);
        assertThat(task.getOperationalPhase()).isEqualTo("planning_pending");
    }

    @Test
    void onTaskCreated_activityNotEnabled_skips() {
        TaskInstanceDocument task = task("t1", "REPAIR");
        service.onTaskCreated(task);
        verify(planningSystem, never()).notifyPlanningRequired(any());
    }

    @Test
    void onTaskCreated_matchingActivity_setsPhaseAndNotifiesWithEmailRecipients() {
        TaskInstanceDocument task = task("t1", "NETWORK_PLAN");
        when(taskRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(territoryEnrichmentService.resolveForTask(task))
                .thenReturn(
                        Optional.of(
                                new ResolvedTerritory(
                                        "US", "IL", "Chicago", "CHI-SOUTH", "CHI-SW")));

        service.onTaskCreated(task);

        assertThat(task.getOperationalPhase()).isEqualTo("planning_pending");
        ArgumentCaptor<PlanningRequest> captor = ArgumentCaptor.forClass(PlanningRequest.class);
        verify(planningSystem).notifyPlanningRequired(captor.capture());
        assertThat(captor.getValue().activityType()).isEqualTo("NETWORK_PLAN");
        assertThat(captor.getValue().taskId()).isEqualTo("t1");
        assertThat(captor.getValue().notifyEmailRecipients()).containsExactly("nalini@tsarolabs.com");
        assertThat(captor.getValue().regionCode()).isEqualTo("US-IL");
        assertThat(captor.getValue().territory()).containsEntry("stateCode", "IL");
    }

    @Test
    void onTaskCreated_texasTerritory_routesToTexasPlannerEmail() {
        TaskInstanceDocument task = task("t1", "NETWORK_PLAN");
        when(taskRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(territoryEnrichmentService.resolveForTask(task))
                .thenReturn(
                        Optional.of(
                                new ResolvedTerritory(
                                        "US", "TX", "Dallas", "DAL-NORTH", "DAL-N")));

        service.onTaskCreated(task);

        ArgumentCaptor<PlanningRequest> captor = ArgumentCaptor.forClass(PlanningRequest.class);
        verify(planningSystem).notifyPlanningRequired(captor.capture());
        assertThat(captor.getValue().notifyEmailRecipients())
                .containsExactly("planner.texas@tsarolabs.com");
        assertThat(captor.getValue().regionCode()).isEqualTo("US-TX");
    }

    @Test
    void onPlanReady_approved_advancesToAssetReservationPending() {
        TaskInstanceDocument task = task("t1", "NETWORK_PLAN");
        task.setOperationalPhase(OperationalPhase.PLANNING_PENDING.wireValue());
        task.setOutputData(
                new java.util.HashMap<>(
                        Map.of(
                                "planning",
                                new java.util.HashMap<>(
                                        Map.of(
                                                "documentFilename",
                                                "wo-1_t1_planning_v1_approved.pdf",
                                                "documentUrl",
                                                "https://files/plan.pdf")))));
        when(taskRepository.findById("t1")).thenReturn(Optional.of(task));
        when(taskRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        TaskInstanceDocument saved =
                service.onPlanReady(
                        new PlanReadyEvent(
                                "wo-1",
                                "t1",
                                "default",
                                "PLAN-9",
                                "BOM-3",
                                "v2",
                                "approved",
                                Map.of()));

        assertThat(saved.getOperationalPhase()).isEqualTo("asset_reservation_pending");
        @SuppressWarnings("unchecked")
        Map<String, Object> planning =
                (Map<String, Object>) saved.getOutputData().get("planning");
        assertThat(planning)
                .containsEntry("planRef", "PLAN-9")
                .containsEntry("bomRef", "BOM-3")
                .containsEntry("approvalStatus", "approved")
                .containsEntry("documentFilename", "wo-1_t1_planning_v1_approved.pdf")
                .containsEntry("documentUrl", "https://files/plan.pdf");
    }

    @Test
    void onPlanReady_rejected_setsExceptionPhase() {
        TaskInstanceDocument task = task("t1", "NETWORK_PLAN");
        when(taskRepository.findById("t1")).thenReturn(Optional.of(task));
        when(taskRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        TaskInstanceDocument saved =
                service.onPlanReady(
                        new PlanReadyEvent(
                                "wo-1", "t1", "default", "PLAN-x", null, "v1", "rejected", Map.of()));

        assertThat(saved.getOperationalPhase()).isEqualTo("exception");
        assertThat(saved.getErrorMessage()).contains("Planning rejected");
    }

    @Test
    void onPlanReady_requiresIds() {
        assertThatThrownBy(() -> service.onPlanReady(new PlanReadyEvent(null, null, "default", null, null, null, null, Map.of())))
                .isInstanceOf(BusinessRuleViolationException.class);
    }

    @Test
    void httpPlanningSystem_postsToWireMock() {
        HttpPlanningSystem http =
                new HttpPlanningSystem(
                        WM.baseUrl() + "/planner/notify",
                        "WFM Planning Request — {workOrderId}/{taskId}",
                        "/integration/planner/plan-ready",
                        RestClient.builder());
        http.notifyPlanningRequired(
                new PlanningRequest(
                        "wo-1",
                        "t1",
                        "default",
                        "NETWORK_PLAN",
                        "high",
                        Instant.parse("2026-08-10T12:00:00Z"),
                        "123 Main",
                        Map.of("lat", 1.0),
                        List.of("doc-1"),
                        "corr-1",
                        List.of("planner@wfm.local"),
                        Map.of("countryCode", "US", "stateCode", "IL", "regionCode", "US-IL"),
                        "US-IL"));

        WM.verify(postRequestedFor(urlPathEqualTo("/planner/notify")));
    }

    @Test
    void httpPlanningSystem_renderSubject_substitutesWorkOrderAndTask() {
        assertThat(
                        HttpPlanningSystem.renderSubject(
                                "Plan {workOrderId}/{taskId}", "WO-42", "TASK-7"))
                .isEqualTo("Plan WO-42/TASK-7");
    }

    @Test
    void properties_requiresPlanning_respectsProviderAndActivityList() {
        PlanningIntegrationProperties props =
                new PlanningIntegrationProperties(
                        "http",
                        List.of("NETWORK_PLAN", "upgrade"),
                        List.of(),
                        Map.of(),
                        new PlanningIntegrationProperties.Http(null, "/integration/planner/plan-ready", null),
                        true,
                        new PlanningIntegrationProperties.SharepointIngest(true, 30_000L));
        assertThat(props.requiresPlanning("network_plan")).isTrue();
        assertThat(props.requiresPlanning("REPAIR")).isFalse();
        assertThat(props.isHttp()).isTrue();
        assertThat(props.resolvedNotifyEmailRecipients()).isEmpty();
    }

    private static TaskInstanceDocument task(String id, String activityType) {
        TaskInstanceDocument doc = new TaskInstanceDocument();
        doc.setId(id);
        doc.setTenantId("default");
        doc.setOrderId("wo-1");
        doc.setName("Install");
        doc.setStatus("pending");
        doc.setOperationalPhase("planning_pending");
        doc.setPriority("high");
        doc.setInputData(Map.of("activity_type", activityType));
        doc.setTaskType("userTask");
        doc.setCreatedAt(Instant.now());
        doc.setUpdatedAt(Instant.now());
        return doc;
    }
}
