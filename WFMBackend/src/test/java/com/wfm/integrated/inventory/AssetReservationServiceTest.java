package com.wfm.integrated.inventory;

import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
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
class AssetReservationServiceTest {

    @RegisterExtension
    static final WireMockExtension WM = MockGateway.extension();

    @Mock
    private AssetReservationRepository reservationRepository;

    @Mock
    private TaskInstanceRepository taskRepository;

    private AssetReservationService stubService;

    @BeforeEach
    void setUp() {
        InventoryIntegrationProperties props =
                new InventoryIntegrationProperties(
                        "stub",
                        new InventoryIntegrationProperties.Uim(null, null, null, null));
        stubService =
                new AssetReservationService(
                        new StubInventoryClient(), props, reservationRepository, taskRepository, null);
    }

    @Test
    void providerInfo_reportsEnabledForStub() {
        assertThat(stubService.providerInfo()).containsEntry("enabled", true).containsEntry("provider", "stub");
    }

    @Test
    void noop_rejectsReserve() {
        InventoryIntegrationProperties noop =
                new InventoryIntegrationProperties("noop", new InventoryIntegrationProperties.Uim(null, null, null, null));
        AssetReservationService svc =
                new AssetReservationService(
                        new NoOpInventoryClient(), noop, reservationRepository, taskRepository, null);
        assertThatThrownBy(
                        () ->
                                svc.reserve(
                                        "t1", "default", "r1", null, null, null, null, 1))
                .isInstanceOf(BusinessRuleViolationException.class);
    }

    @Test
    void search_stub_returnsCatalogMatches() {
        List<InventoryResource> found =
                stubService.search(
                        new InventorySearchQuery(
                                null, "ONT-3200", null, null, null, null, true, 10, 0));
        assertThat(found).isNotEmpty();
        assertThat(found.get(0).partNumber()).isEqualTo("ONT-3200");
    }

    @Test
    void reserve_stub_persistsAndSetsAssetsReservedPhase() {
        TaskInstanceDocument task = task("t1", "wo-1");
        when(taskRepository.findById("t1")).thenReturn(Optional.of(task));
        when(taskRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(reservationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var result =
                stubService.reserve(
                        "t1",
                        "default",
                        "stub-ont-001",
                        "PhysicalDevice",
                        "ONT-3200",
                        "SN-STUB-001",
                        "WAREHOUSE-CENTRAL",
                        1);

        assertThat(result.get("operational_phase")).isEqualTo("assets_reserved");
        ArgumentCaptor<AssetReservationDocument> captor =
                ArgumentCaptor.forClass(AssetReservationDocument.class);
        verify(reservationRepository).save(captor.capture());
        assertThat(captor.getValue().getExternalResourceId()).isEqualTo("stub-ont-001");
        assertThat(captor.getValue().getStatus()).isEqualTo("reserved");
        assertThat(task.getOperationalPhase()).isEqualTo("assets_reserved");
    }

    @Test
    void uimClient_searchAndReserve_hitWireMock() {
        UimInventoryClient client =
                new UimInventoryClient(
                        new InventoryIntegrationProperties.Uim(
                                WM.baseUrl(),
                                "uim",
                                "secret",
                                "/Inventory/RSOpenAPI/resourceInventoryManagement/v4"),
                        RestClient.builder());

        List<InventoryResource> found =
                client.search(
                        new InventorySearchQuery(
                                null, "ONT-3200", null, null, null, null, true, 20, 0));
        assertThat(found).isNotEmpty();
        WM.verify(getRequestedFor(urlPathEqualTo("/Inventory/RSOpenAPI/resourceInventoryManagement/v4/physicalDevice")));

        InventoryReservationResult reserved =
                client.reserve(
                        new InventoryReserveRequest(
                                "t1",
                                "wo-1",
                                "default",
                                "4-1650004",
                                "PhysicalDevice",
                                "ONT-3200",
                                "SN123456",
                                "WAREHOUSE-CENTRAL",
                                1));
        assertThat(reserved.status()).isEqualTo("reserved");
        WM.verify(
                postRequestedFor(
                        urlPathMatching(
                                "/Inventory/RSOpenAPI/resourceInventoryManagement/v4/resourceReservation/.+/reserveResource")));
    }

    private static TaskInstanceDocument task(String id, String orderId) {
        TaskInstanceDocument doc = new TaskInstanceDocument();
        doc.setId(id);
        doc.setOrderId(orderId);
        doc.setTenantId("default");
        doc.setStatus("pending");
        doc.setOperationalPhase("asset_reservation_pending");
        doc.setCreatedAt(Instant.now());
        doc.setUpdatedAt(Instant.now());
        return doc;
    }
}
