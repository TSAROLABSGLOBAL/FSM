package com.wfm.integrated.inventory;

import static com.github.tomakehurst.wiremock.client.WireMock.patchRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.config.InventoryIntegrationProperties;
import com.wfm.integrated.inventory.domain.AssetReservationDocument;
import com.wfm.integrated.inventory.repository.AssetReservationRepository;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.phase.OperationalPhase;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import com.wfm.integrated.testsupport.MockGateway;
import java.time.Instant;
import java.util.List;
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
class AssetInventorySyncServiceTest {

    @RegisterExtension
    static final WireMockExtension WM = MockGateway.extension();

    @Mock
    private AssetReservationRepository reservationRepository;

    @Mock
    private TaskInstanceRepository taskRepository;

    private StubInventoryClient stubClient;
    private AssetInventorySyncService service;

    @BeforeEach
    void setUp() {
        stubClient = new StubInventoryClient();
        InventoryIntegrationProperties props =
                new InventoryIntegrationProperties(
                        "stub",
                        new InventoryIntegrationProperties.Uim(null, null, null, null));
        service =
                new AssetInventorySyncService(
                        stubClient, props, reservationRepository, taskRepository);
    }

    @Test
    void noop_skipsSync() {
        InventoryIntegrationProperties noop =
                new InventoryIntegrationProperties(
                        "noop", new InventoryIntegrationProperties.Uim(null, null, null, null));
        AssetInventorySyncService svc =
                new AssetInventorySyncService(
                        new NoOpInventoryClient(), noop, reservationRepository, taskRepository);
        assertThat(svc.syncOnTaskComplete("t1", "default"))
                .containsEntry("status", "skipped")
                .containsEntry("reason", "inventory_provider_noop");
    }

    @Test
    void sync_consumesReservedAndReturnsUnused() {
        TaskInstanceDocument task = task("t1");
        when(taskRepository.findById("t1")).thenReturn(Optional.of(task));
        when(taskRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        AssetReservationDocument install = reserved("r1", "t1", "stub-ont-001");
        install.setCustodyStatus("installed");
        AssetReservationDocument unused = reserved("r2", "t1", "stub-ont-002");
        unused.setCustodyStatus("returned");
        unused.setStatus("returned");

        // Pre-reserve in stub so consume/return clears maps
        stubClient.reserve(
                new InventoryReserveRequest(
                        "t1", "wo-1", "default", "stub-ont-001", null, null, null, null, 1));
        stubClient.reserve(
                new InventoryReserveRequest(
                        "t1", "wo-1", "default", "stub-ont-002", null, null, null, null, 1));

        when(reservationRepository.findByTaskIdOrderByCreatedAtDesc("t1"))
                .thenReturn(List.of(install, unused));
        when(reservationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var summary = service.syncOnTaskComplete("t1", "default");
        assertThat(summary.get("status")).isEqualTo("synced");
        assertThat(stubClient.wasInstalled("stub-ont-001")).isTrue();
        assertThat(install.getStatus()).isEqualTo("consumed");
        assertThat(unused.getStatus()).isEqualTo("returned_synced");
        assertThat(install.getSyncStatus()).isEqualTo("synced");
    }

    @Test
    void sync_failure_setsExceptionPhase() {
        InventoryClient failing =
                new InventoryClient() {
                    @Override
                    public java.util.List<InventoryResource> search(InventorySearchQuery query) {
                        return List.of();
                    }

                    @Override
                    public InventoryReservationResult reserve(InventoryReserveRequest request) {
                        return null;
                    }

                    @Override
                    public void unreserve(String reservationNumber, String externalResourceId) {}

                    @Override
                    public void consumeInstall(InventoryConsumeRequest request) {
                        throw new RuntimeException("UIM down");
                    }
                };
        InventoryIntegrationProperties props =
                new InventoryIntegrationProperties(
                        "stub",
                        new InventoryIntegrationProperties.Uim(null, null, null, null));
        AssetInventorySyncService svc =
                new AssetInventorySyncService(
                        failing, props, reservationRepository, taskRepository);

        TaskInstanceDocument task = task("t1");
        when(taskRepository.findById("t1")).thenReturn(Optional.of(task));
        when(taskRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        AssetReservationDocument line = reserved("r1", "t1", "stub-ont-001");
        when(reservationRepository.findByTaskIdOrderByCreatedAtDesc("t1"))
                .thenReturn(List.of(line));
        when(reservationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        assertThatThrownBy(() -> svc.syncOnTaskComplete("t1", "default"))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Inventory sync failed");
        assertThat(task.getOperationalPhase())
                .isEqualTo(OperationalPhase.EXCEPTION.wireValue());
        assertThat(line.getSyncStatus()).isEqualTo("failed");
    }

    @Test
    void uimConsumeInstall_hitsWireMockPatch() {
        UimInventoryClient client =
                new UimInventoryClient(
                        new InventoryIntegrationProperties.Uim(
                                WM.baseUrl(),
                                "uim",
                                "secret",
                                "/Inventory/RSOpenAPI/resourceInventoryManagement/v4"),
                        RestClient.builder());

        client.consumeInstall(
                new InventoryConsumeRequest(
                        "t1",
                        "wo-1",
                        "default",
                        "4-1650004",
                        "WFM-default-wo-1-t1",
                        "SN123456",
                        "PhysicalDevice",
                        "WAREHOUSE-CENTRAL"));

        WM.verify(
                patchRequestedFor(
                        urlPathMatching(
                                "/Inventory/RSOpenAPI/resourceInventoryManagement/v4/physicalDevice/.+")));
        WM.verify(
                postRequestedFor(
                        urlPathMatching(
                                "/Inventory/RSOpenAPI/resourceInventoryManagement/v4/resourceReservation/.+/unreserveResources")));
    }

    @Test
    void releaseOpenForTask_unreservesReservedLines() {
        AssetReservationDocument line = reserved("r1", "t1", "stub-ont-001");
        stubClient.reserve(
                new InventoryReserveRequest(
                        "t1", "wo-1", "default", "stub-ont-001", null, null, null, null, 1));
        when(reservationRepository.findByTaskIdOrderByCreatedAtDesc("t1"))
                .thenReturn(List.of(line));
        when(reservationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        int n = service.releaseOpenForTask("t1");
        assertThat(n).isEqualTo(1);
        assertThat(line.getStatus()).isEqualTo("released");
        ArgumentCaptor<AssetReservationDocument> captor =
                ArgumentCaptor.forClass(AssetReservationDocument.class);
        verify(reservationRepository).save(captor.capture());
        assertThat(captor.getValue().getSyncStatus()).isEqualTo("synced");
    }

    private static TaskInstanceDocument task(String id) {
        TaskInstanceDocument doc = new TaskInstanceDocument();
        doc.setId(id);
        doc.setTenantId("default");
        doc.setStatus("in_progress");
        doc.setOperationalPhase("evidence_uploaded");
        doc.setCreatedAt(Instant.now());
        doc.setUpdatedAt(Instant.now());
        return doc;
    }

    private static AssetReservationDocument reserved(String id, String taskId, String resourceId) {
        AssetReservationDocument row = new AssetReservationDocument();
        row.setId(id);
        row.setTaskId(taskId);
        row.setTenantId("default");
        row.setWorkOrderId("wo-1");
        row.setExternalResourceId(resourceId);
        row.setStatus("reserved");
        row.setReservationNumber("WFM-STUB-" + id);
        row.setProvider("stub");
        row.setCreatedAt(Instant.now());
        row.setUpdatedAt(Instant.now());
        return row;
    }
}
